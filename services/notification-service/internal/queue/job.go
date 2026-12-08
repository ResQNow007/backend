package queue

import (
	"context"
	"notification-service/internal/domain/entity"
	"time"
)

type DeliveryJob struct {
	DeliveryID       string                          `json:"delivery_id"`
	NotificationID   string                          `json:"notification_id"`
	EventID          string                          `json:"event_id"`
	UserID           string                          `json:"user_id"`
	Device           *entity.UserDevice              `json:"device"`
	Title            string                          `json:"title"`
	Body             string                          `json:"body"`
	Data             map[string]any                  `json:"data,omitempty"`
	NotificationType string                          `json:"notification_type"`
	Attempts         int                             `json:"attempts"`
	EnqueuedAt       time.Time                       `json:"enqueued_at"`
	AckFunc          func(ctx context.Context) error `json:"-"`
}
