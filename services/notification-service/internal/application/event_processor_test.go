package application

import (
	"context"
	"notification-service/configs"
	"notification-service/internal/domain/entity"
	"notification-service/internal/queue"
	"testing"
	"time"
)

type testDeviceRepo struct {
	devicesByUser map[string][]*entity.UserDevice
}

func (r *testDeviceRepo) Register(context.Context, *entity.UserDevice) error    { return nil }
func (r *testDeviceRepo) Deactivate(context.Context, string, string) error    { return nil }
func (r *testDeviceRepo) DeactivateByToken(context.Context, string) error     { return nil }
func (r *testDeviceRepo) Delete(context.Context, string, string) error        { return nil }
func (r *testDeviceRepo) FindByUserID(context.Context, string) ([]*entity.UserDevice, error) {
	return nil, nil
}
func (r *testDeviceRepo) FindByDeviceID(context.Context, string, string) (*entity.UserDevice, error) {
	return nil, nil
}
func (r *testDeviceRepo) FindActiveByUserID(_ context.Context, userID string) ([]*entity.UserDevice, error) {
	return r.devicesByUser[userID], nil
}
func (r *testDeviceRepo) FindActiveByUserIDs(_ context.Context, userIDs []string) (map[string][]*entity.UserDevice, error) {
	out := make(map[string][]*entity.UserDevice, len(userIDs))
	for _, uid := range userIDs {
		out[uid] = r.devicesByUser[uid]
	}
	return out, nil
}
func (r *testDeviceRepo) FindAllActiveUserIDs(context.Context) ([]string, error) {
	return nil, nil
}

type testPrefRepo struct{}

func (r *testPrefRepo) GetByUserID(_ context.Context, userID string) (*entity.NotificationPreferences, error) {
	return entity.DefaultPreferences(userID), nil
}
func (r *testPrefRepo) Upsert(context.Context, *entity.NotificationPreferences) error { return nil }

type testTemplateRepo struct{}

func (r *testTemplateRepo) FindByTypeAndLocale(context.Context, string, string) (*entity.NotificationTemplate, error) {
	return &entity.NotificationTemplate{
		TitleTemplate: "Urgence à proximité !",
		BodyTemplate:  "Incident près de vous",
	}, nil
}
func (r *testTemplateRepo) Upsert(context.Context, *entity.NotificationTemplate) error { return nil }
func (r *testTemplateRepo) SeedDefaultTemplates(context.Context) error                 { return nil }

type testNotifRepo struct {
	seen map[string]bool
}

func (r *testNotifRepo) CreateIdempotent(_ context.Context, n *entity.Notification) (bool, error) {
	key := n.EventID + ":" + n.UserID
	if r.seen[key] {
		return false, nil
	}
	r.seen[key] = true
	return true, nil
}
func (r *testNotifRepo) UpdateStatus(context.Context, string, entity.NotificationStatus) error {
	return nil
}
func (r *testNotifRepo) FindByUserID(context.Context, string, int, int) ([]*entity.Notification, error) {
	return nil, nil
}

func TestProcessEvent_DeduplicatesSamePushTokenAndTargets(t *testing.T) {
	responderID := "83a4dcdc-edd0-4670-a479-144700540319"
	sharedToken := "fcm-token-abc"

	devRepo := &testDeviceRepo{
		devicesByUser: map[string][]*entity.UserDevice{
			responderID: {
				{
					ID:        "row-1",
					UserID:    responderID,
					DeviceID:  "android-device-1",
					Platform:  entity.PlatformAndroid,
					PushToken: sharedToken,
					IsActive:  true,
				},
				{
					ID:        "row-2",
					UserID:    responderID,
					DeviceID:  "android-device-1",
					Platform:  entity.PlatformAndroid,
					PushToken: sharedToken,
					IsActive:  true,
				},
				{
					ID:        "row-3",
					UserID:    responderID,
					DeviceID:  "android-device-2",
					Platform:  entity.PlatformAndroid,
					PushToken: "fcm-token-distinct",
					IsActive:  true,
				},
			},
		},
	}

	q := queue.NewDeliveryQueue(10)
	processor := NewEventProcessor(
		NewTargetResolver(devRepo),
		NewPreferenceService(&testPrefRepo{}),
		NewTemplateService(&testTemplateRepo{}),
		NewDeliveryService(q),
		NewRetryService(configs.RetryConfig{MaxAttempts: 3}, configs.KafkaTopics{}, nil),
		&testNotifRepo{seen: make(map[string]bool)},
	)

	event := entity.EventEnvelope{
		EventID:    "dispatch-incident-1",
		EventType:  "incident.nearby",
		Version:    1,
		Producer:   "geolocation-service",
		OccurredAt: time.Now().UTC(),
		Target: entity.Target{
			Type:         entity.TargetTypeResponder,
			ResponderIDs: []string{responderID, responderID},
		},
		Data: map[string]any{"incident_id": "incident-1"},
	}

	if err := processor.ProcessEvent(context.Background(), event, nil); err != nil {
		t.Fatalf("unexpected error: %v", err)
	}

	// Drain queue and count scheduled jobs
	count := 0
	for {
		select {
		case <-q.Jobs():
			count++
		default:
			goto done
		}
	}
done:
	if count != 2 {
		t.Fatalf("expected 2 deduplicated jobs (one per distinct push token), got %d", count)
	}

	// Re-processing the same event_id must produce 0 jobs
	if err := processor.ProcessEvent(context.Background(), event, nil); err != nil {
		t.Fatalf("unexpected error on duplicate event: %v", err)
	}
	select {
	case job := <-q.Jobs():
		t.Fatalf("expected 0 jobs on duplicate event, got job for token %s", job.Device.PushToken)
	default:
	}
}
