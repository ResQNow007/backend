package push

import (
	"context"
	"fmt"
	"log"
	"notification-service/configs"
	"notification-service/internal/domain/entity"
	"os"
	"strings"

	firebase "firebase.google.com/go/v4"
	"firebase.google.com/go/v4/messaging"
	"google.golang.org/api/option"
)

// FCMProvider implements domain.PushProvider using the official Firebase Cloud Messaging Go SDK.
type FCMProvider struct {
	cfg    configs.FCMConfig
	client *messaging.Client
}

// NewFCMProvider creates a production-ready FCM push provider using Firebase credentials.
// If CredentialsPath is empty, it returns a disabled provider that logs notifications instead of failing startup.
func NewFCMProvider(cfg configs.FCMConfig) (*FCMProvider, error) {
	if strings.TrimSpace(cfg.CredentialsPath) == "" {
		log.Println("[FCM] WARNING: FCM_CREDENTIALS_PATH is empty; push notifications will be logged (dry-run mode).")
		return &FCMProvider{cfg: cfg, client: nil}, nil
	}

	if _, err := os.Stat(cfg.CredentialsPath); err != nil {
		return nil, fmt.Errorf("FCM credentials file not accessible at %q: %w", cfg.CredentialsPath, err)
	}

	ctx := context.Background()
	opt := option.WithAuthCredentialsFile(option.ServiceAccount, cfg.CredentialsPath)
	firebaseApp, err := firebase.NewApp(ctx, nil, opt)
	if err != nil {
		return nil, fmt.Errorf("failed to initialize Firebase app: %w", err)
	}

	fcmClient, err := firebaseApp.Messaging(ctx)
	if err != nil {
		return nil, fmt.Errorf("failed to get FCM messaging client: %w", err)
	}

	return &FCMProvider{
		cfg:    cfg,
		client: fcmClient,
	}, nil
}

// NewFCMProviderWithClient creates an FCM provider with an existing messaging.Client.
func NewFCMProviderWithClient(client *messaging.Client) *FCMProvider {
	return &FCMProvider{
		client: client,
	}
}

func (f *FCMProvider) Name() string {
	return "fcm"
}

// Send sends a push notification via Firebase Cloud Messaging SDK.
func (f *FCMProvider) Send(ctx context.Context, notification entity.PushNotification) (*entity.SendResult, error) {
	if f.client == nil {
		dryRunID := "dry-run-" + notification.DeliveryID
		log.Printf("[FCM DRY-RUN] Would send push to token=%s topic=%s title=%q body=%q",
			notification.PushToken, notification.Topic, notification.Title, notification.Body)
		return &entity.SendResult{
			Success:           true,
			ProviderMessageID: &dryRunID,
		}, nil
	}

	message := &messaging.Message{
		Notification: &messaging.Notification{
			Title: notification.Title,
			Body:  notification.Body,
		},
		Data: f.convertData(notification.Data),
		Android: &messaging.AndroidConfig{
			Priority: "high",
			Notification: &messaging.AndroidNotification{
				Sound:        notification.Sound,
				DefaultSound: notification.Sound == "",
				Tag:          notification.NotificationID,
			},
		},
	}

	if notification.Topic != "" {
		message.Topic = notification.Topic
	} else {
		message.Token = notification.PushToken
	}

	msgID, err := f.client.Send(ctx, message)
	if err != nil {
		errMsg := err.Error()
		isInvalidToken := f.IsUnregisteredError(err)
		isPermanent := isInvalidToken || messaging.IsInvalidArgument(err)

		if messaging.IsQuotaExceeded(err) || messaging.IsUnavailable(err) {
			isPermanent = false
		}

		return &entity.SendResult{
			Success:        false,
			IsPermanent:    isPermanent,
			IsInvalidToken: isInvalidToken,
			ErrorMessage:   &errMsg,
		}, err
	}

	return &entity.SendResult{
		Success:           true,
		ProviderMessageID: &msgID,
	}, nil
}

// IsUnregisteredError checks if the error indicates an unregistered/invalid FCM token.
func (f *FCMProvider) IsUnregisteredError(err error) bool {
	if err == nil {
		return false
	}

	errStr := strings.ToLower(err.Error())
	return messaging.IsUnregistered(err) ||
		messaging.IsInvalidArgument(err) ||
		strings.Contains(errStr, "unregistered") ||
		strings.Contains(errStr, "invalidregistration") ||
		strings.Contains(errStr, "notregistered") ||
		strings.Contains(errStr, "registration-token-not-registered")
}

// convertData converts map[string]any to map[string]string for FCM.
func (f *FCMProvider) convertData(data map[string]any) map[string]string {
	if data == nil {
		return nil
	}

	result := make(map[string]string, len(data))
	for k, v := range data {
		result[k] = fmt.Sprintf("%v", v)
	}
	return result
}
