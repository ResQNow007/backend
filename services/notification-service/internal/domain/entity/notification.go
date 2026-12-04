package entity

import (
	"time"
)

type NotificationStatus string

const (
	NotificationStatusPending    NotificationStatus = "PENDING"
	NotificationStatusProcessing NotificationStatus = "PROCESSING"
	NotificationStatusSent       NotificationStatus = "SENT"
	NotificationStatusFailed     NotificationStatus = "FAILED"
)

type Notification struct {
	ID          string             `gorm:"type:uuid;primaryKey;default:gen_random_uuid()" json:"id"`
	EventID     string             `gorm:"type:varchar(255);not null;uniqueIndex:idx_notifications_event_user" json:"event_id"`
	UserID      string             `gorm:"type:uuid;not null;uniqueIndex:idx_notifications_event_user;index" json:"user_id"`
	Type        string             `gorm:"type:varchar(100);not null;index" json:"type"`
	Title       string             `gorm:"type:text;not null" json:"title"`
	Body        string             `gorm:"type:text;not null" json:"body"`
	Data        map[string]any     `gorm:"serializer:json;type:jsonb" json:"data,omitempty"`
	Status      NotificationStatus `gorm:"type:varchar(32);not null;default:'PROCESSING'" json:"status"`
	CreatedAt   time.Time          `gorm:"not null;autoCreateTime;index" json:"created_at"`
	ScheduledAt *time.Time         `json:"scheduled_at,omitempty"`
}

func (Notification) TableName() string {
	return "notifications"
}
