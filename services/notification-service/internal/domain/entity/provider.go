package entity

import (
	"context"
)

type PushNotification struct {
	NotificationID string         `json:"notification_id"`
	DeliveryID     string         `json:"delivery_id"`
	DeviceID       string         `json:"device_id"`
	PushToken      string         `json:"push_token"`
	Platform       Platform       `json:"platform"`
	Title          string         `json:"title"`
	Body           string         `json:"body"`
	Data           map[string]any `json:"data,omitempty"`
	Badge          *int           `json:"badge,omitempty"`
	Sound          string         `json:"sound,omitempty"`
	Topic          string         `json:"topic,omitempty"`
	IdempotencyKey string         `json:"idempotency_key,omitempty"`
}

type SendResult struct {
	Success           bool    `json:"success"`
	ProviderMessageID *string `json:"provider_message_id,omitempty"`
	IsPermanent       bool    `json:"is_permanent"`
	IsInvalidToken    bool    `json:"is_invalid_token"`
	ErrorMessage      *string `json:"error_message,omitempty"`
}

type PushProvider interface {
	Name() string
	Send(ctx context.Context, notification PushNotification) (*SendResult, error)
}
