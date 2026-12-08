package http

import (
	"bytes"
	"context"
	"crypto/rand"
	"crypto/rsa"
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"testing"
	"time"

	"notification-service/configs"
	"notification-service/internal/application"
	"notification-service/internal/domain/entity"
	"notification-service/internal/infrastructure/push"
	"notification-service/internal/queue"

	"github.com/golang-jwt/jwt/v4"
)

type stubDeviceRepo struct {
	devices []*entity.UserDevice
}

type stubPreferenceRepo struct{}
type stubTemplateRepo struct{}
type stubNotificationRepo struct {
	items []*entity.Notification
}

func (s *stubDeviceRepo) Register(ctx context.Context, device *entity.UserDevice) error {
	s.devices = append(s.devices, device)
	return nil
}
func (s *stubDeviceRepo) Deactivate(ctx context.Context, userID, deviceID string) error { return nil }
func (s *stubDeviceRepo) DeactivateByToken(ctx context.Context, pushToken string) error { return nil }
func (s *stubDeviceRepo) Delete(ctx context.Context, userID, deviceID string) error     { return nil }
func (s *stubDeviceRepo) FindByUserID(ctx context.Context, userID string) ([]*entity.UserDevice, error) {
	return s.devices, nil
}
func (s *stubDeviceRepo) FindByDeviceID(ctx context.Context, userID, deviceID string) (*entity.UserDevice, error) {
	return nil, nil
}
func (s *stubDeviceRepo) FindActiveByUserID(ctx context.Context, userID string) ([]*entity.UserDevice, error) {
	return s.devices, nil
}
func (s *stubDeviceRepo) FindActiveByUserIDs(ctx context.Context, userIDs []string) (map[string][]*entity.UserDevice, error) {
	res := make(map[string][]*entity.UserDevice)
	for _, uid := range userIDs {
		res[uid] = s.devices
	}
	return res, nil
}
func (s *stubDeviceRepo) FindAllActiveUserIDs(ctx context.Context) ([]string, error) {
	seen := map[string]bool{}
	var ids []string
	for _, d := range s.devices {
		if d.IsActive && !seen[d.UserID] {
			seen[d.UserID] = true
			ids = append(ids, d.UserID)
		}
	}
	return ids, nil
}

func (s *stubPreferenceRepo) GetByUserID(ctx context.Context, userID string) (*entity.NotificationPreferences, error) {
	return entity.DefaultPreferences(userID), nil
}
func (s *stubPreferenceRepo) Upsert(ctx context.Context, pref *entity.NotificationPreferences) error {
	return nil
}

func (s *stubTemplateRepo) FindByTypeAndLocale(ctx context.Context, notificationType, locale string) (*entity.NotificationTemplate, error) {
	return &entity.NotificationTemplate{
		TitleTemplate: "Alerte SOS",
		BodyTemplate:  "Incident mis à jour",
	}, nil
}
func (s *stubTemplateRepo) Upsert(ctx context.Context, template *entity.NotificationTemplate) error {
	return nil
}
func (s *stubTemplateRepo) SeedDefaultTemplates(ctx context.Context) error {
	return nil
}

func (s *stubNotificationRepo) CreateIdempotent(ctx context.Context, n *entity.Notification) (bool, error) {
	for _, existing := range s.items {
		if existing.EventID == n.EventID && existing.UserID == n.UserID {
			return false, nil
		}
	}
	s.items = append(s.items, n)
	return true, nil
}
func (s *stubNotificationRepo) UpdateStatus(ctx context.Context, id string, status entity.NotificationStatus) error {
	return nil
}
func (s *stubNotificationRepo) FindByUserID(ctx context.Context, userID string, limit, offset int) ([]*entity.Notification, error) {
	var out []*entity.Notification
	for _, n := range s.items {
		if n.UserID == userID {
			out = append(out, n)
		}
	}
	return out, nil
}

type stubPushProvider struct{}

func (p *stubPushProvider) Name() string { return "stub" }
func (p *stubPushProvider) Send(ctx context.Context, n entity.PushNotification) (*entity.SendResult, error) {
	msgID := "test-msg-id"
	return &entity.SendResult{
		Success:           true,
		ProviderMessageID: &msgID,
	}, nil
}

func TestNewRouterRegistersExpectedRoutes(t *testing.T) {
	privKey, err := rsa.GenerateKey(rand.Reader, 2048)
	if err != nil {
		t.Fatalf("failed to generate rsa key: %v", err)
	}

	devRepo := &stubDeviceRepo{}
	prefRepo := &stubPreferenceRepo{}
	tmplRepo := &stubTemplateRepo{}
	notifRepo := &stubNotificationRepo{}
	deliveryQueue := queue.NewDeliveryQueue(10)

	providerRouter := push.NewProviderRouter()
	stubProv := &stubPushProvider{}
	providerRouter.Register(entity.PlatformAndroid, stubProv)
	providerRouter.SetFallback(stubProv)

	targetResolver := application.NewTargetResolver(devRepo)
	prefService := application.NewPreferenceService(prefRepo)
	tmplService := application.NewTemplateService(tmplRepo)
	deliveryService := application.NewDeliveryService(deliveryQueue)
	retryService := application.NewRetryService(
		configs.RetryConfig{MaxAttempts: 3},
		configs.KafkaTopics{},
		nil,
	)

	eventProcessor := application.NewEventProcessor(
		targetResolver,
		prefService,
		tmplService,
		deliveryService,
		retryService,
		notifRepo,
	)

	cfg := &configs.Config{
		Env:              "test",
		EnableTestRoutes: true,
		JWT: configs.JWTConfig{
			Issuer: "resqnow-auth",
		},
	}

	r := NewRouter(cfg, &privKey.PublicKey, devRepo, prefRepo, notifRepo, eventProcessor, providerRouter)

	signAccessToken := func(userID string) string {
		claims := jwt.MapClaims{
			"sub":        userID,
			"iss":        "resqnow-auth",
			"token_type": "access",
			"roles":      []string{"USER"},
			"iat":        time.Now().Unix(),
			"exp":        time.Now().Add(15 * time.Minute).Unix(),
		}
		tok := jwt.NewWithClaims(jwt.SigningMethodRS256, claims)
		signed, err := tok.SignedString(privKey)
		if err != nil {
			t.Fatalf("failed to sign jwt: %v", err)
		}
		return signed
	}

	t.Run("health endpoints", func(t *testing.T) {
		for _, path := range []string{"/health", "/actuator/health", "/api/v1/notifications/health"} {
			req := httptest.NewRequest(http.MethodGet, path, nil)
			res := httptest.NewRecorder()
			r.ServeHTTP(res, req)
			if res.Code != http.StatusOK {
				t.Fatalf("expected status 200 on %s, got %d", path, res.Code)
			}
		}
	})

	t.Run("preferences route requires auth", func(t *testing.T) {
		req := httptest.NewRequest(http.MethodGet, "/api/v1/notifications/preferences", nil)
		res := httptest.NewRecorder()
		r.ServeHTTP(res, req)

		if res.Code != http.StatusUnauthorized {
			t.Fatalf("expected status 401 without auth context, got %d", res.Code)
		}
	})

	t.Run("register device and get preferences with ResQNow JWT", func(t *testing.T) {
		userID := "11111111-1111-1111-1111-111111111111"
		token := signAccessToken(userID)

		body := map[string]any{
			"device_id":   "jwt-device-1",
			"platform":    "android",
			"push_token":  "token-jwt-123",
			"device_name": "Pixel 8",
		}
		raw, _ := json.Marshal(body)

		req := httptest.NewRequest(http.MethodPost, "/api/v1/notifications/devices", bytes.NewReader(raw))
		req.Header.Set("Content-Type", "application/json")
		req.Header.Set("Authorization", "Bearer "+token)
		res := httptest.NewRecorder()
		r.ServeHTTP(res, req)

		if res.Code != http.StatusCreated {
			t.Fatalf("expected status 201, got %d. Body: %s", res.Code, res.Body.String())
		}

		prefReq := httptest.NewRequest(http.MethodGet, "/api/v1/notifications/preferences", nil)
		prefReq.Header.Set("Authorization", "Bearer "+token)
		prefRes := httptest.NewRecorder()
		r.ServeHTTP(prefRes, prefReq)

		if prefRes.Code != http.StatusOK {
			t.Fatalf("expected status 200, got %d. Body: %s", prefRes.Code, prefRes.Body.String())
		}
	})

	t.Run("test devices registration without auth", func(t *testing.T) {
		body := map[string]any{
			"user_id":     "11111111-1111-1111-1111-111111111111",
			"device_id":   "test-device-1",
			"platform":    "android",
			"push_token":  "token-xyz-123",
			"device_name": "Pixel 7",
		}
		raw, _ := json.Marshal(body)

		req := httptest.NewRequest(http.MethodPost, "/api/v1/notifications/test/devices", bytes.NewReader(raw))
		req.Header.Set("Content-Type", "application/json")
		res := httptest.NewRecorder()
		r.ServeHTTP(res, req)

		if res.Code != http.StatusCreated {
			t.Fatalf("expected status 201, got %d. Body: %s", res.Code, res.Body.String())
		}
	})

	t.Run("send-direct to token", func(t *testing.T) {
		body := map[string]any{
			"push_token": "token-xyz-123",
			"platform":   "android",
			"title":      "Direct Test Title",
			"body":       "Direct Test Body",
		}
		raw, _ := json.Marshal(body)

		req := httptest.NewRequest(http.MethodPost, "/api/v1/notifications/send-direct", bytes.NewReader(raw))
		req.Header.Set("Content-Type", "application/json")
		res := httptest.NewRecorder()
		r.ServeHTTP(res, req)

		if res.Code != http.StatusOK {
			t.Fatalf("expected status 200, got %d. Body: %s", res.Code, res.Body.String())
		}
	})

	t.Run("events simulation without Kafka", func(t *testing.T) {
		body := map[string]any{
			"event_type": "incident.created",
			"target": map[string]any{
				"type":     "USER",
				"user_ids": []string{"11111111-1111-1111-1111-111111111111"},
			},
			"data": map[string]any{
				"incident_id": "12345",
			},
		}
		raw, _ := json.Marshal(body)

		req := httptest.NewRequest(http.MethodPost, "/api/v1/notifications/events", bytes.NewReader(raw))
		req.Header.Set("Content-Type", "application/json")
		res := httptest.NewRecorder()
		r.ServeHTTP(res, req)

		if res.Code != http.StatusOK {
			t.Fatalf("expected status 200, got %d. Body: %s", res.Code, res.Body.String())
		}
	})
}
