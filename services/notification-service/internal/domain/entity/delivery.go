package entity

import (
	"time"
)

type DeliveryStatus string

const (
	DeliveryStatusPending      DeliveryStatus = "PENDING"
	DeliveryStatusProcessing   DeliveryStatus = "PROCESSING"
	DeliveryStatusSent         DeliveryStatus = "SENT"
	DeliveryStatusFailed       DeliveryStatus = "FAILED"
	DeliveryStatusRetrying     DeliveryStatus = "RETRYING"
	DeliveryStatusInvalidToken DeliveryStatus = "INVALID_TOKEN"
	DeliveryStatusCancelled    DeliveryStatus = "CANCELLED"
)

type Delivery struct {
	ID                string         `json:"id"`
	NotificationID    string         `json:"notification_id"`
	DeviceID          string         `json:"device_id"`
	Provider          string         `json:"provider"`
	Status            DeliveryStatus `json:"status"`
	Attempts          int            `json:"attempts"`
	ProviderMessageID *string        `json:"provider_message_id,omitempty"`
	LastError         *string        `json:"last_error,omitempty"`
	CreatedAt         time.Time      `json:"created_at"`
	SentAt            *time.Time     `json:"sent_at,omitempty"`
}
