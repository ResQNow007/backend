package request

import (
	"notification-service/internal/domain/entity"
	"time"

	"github.com/google/uuid"
)

type TargetRequest struct {
	Type         entity.TargetType `json:"type" binding:"required"`
	UserIDs      []string          `json:"user_ids,omitempty"`
	ResponderIDs []string          `json:"responder_ids,omitempty"`
	DriverIDs    []string          `json:"driver_ids,omitempty"`
	StoreIDs     []string          `json:"store_ids,omitempty"`
	Roles        []string          `json:"roles,omitempty"`
	City         string            `json:"city,omitempty"`
	Topic        string            `json:"topic,omitempty"`
}

type SendEventRequest struct {
	EventID    string         `json:"event_id"`
	EventType  string         `json:"event_type" binding:"required"`
	Version    int            `json:"version"`
	Producer   string         `json:"producer"`
	OccurredAt *time.Time     `json:"occurred_at"`
	Target     TargetRequest  `json:"target" binding:"required"`
	Data       map[string]any `json:"data"`
}

func (r *SendEventRequest) ToEventEnvelope() entity.EventEnvelope {
	eventID := r.EventID
	if eventID == "" {
		eventID = uuid.New().String()
	}

	producer := r.Producer
	if producer == "" {
		producer = "http-api"
	}

	version := r.Version
	if version <= 0 {
		version = 1
	}

	occurredAt := time.Now().UTC()
	if r.OccurredAt != nil && !r.OccurredAt.IsZero() {
		occurredAt = r.OccurredAt.UTC()
	}

	data := r.Data
	if data == nil {
		data = make(map[string]any)
	}

	return entity.EventEnvelope{
		EventID:    eventID,
		EventType:  r.EventType,
		Version:    version,
		Producer:   producer,
		OccurredAt: occurredAt,
		Target: entity.Target{
			Type:         r.Target.Type,
			UserIDs:      r.Target.UserIDs,
			ResponderIDs: r.Target.ResponderIDs,
			DriverIDs:    r.Target.DriverIDs,
			StoreIDs:     r.Target.StoreIDs,
			Roles:        r.Target.Roles,
			City:         r.Target.City,
			Topic:        r.Target.Topic,
		},
		Data: data,
	}
}

type SendDirectPushRequest struct {
	PushToken string         `json:"push_token"`
	UserID    string         `json:"user_id"`
	Platform  string         `json:"platform"`
	Title     string         `json:"title" binding:"required"`
	Body      string         `json:"body" binding:"required"`
	Data      map[string]any `json:"data"`
	Sound     string         `json:"sound"`
	Topic     string         `json:"topic"`
}

type RegisterTestDeviceRequest struct {
	UserID     string `json:"user_id" binding:"required"`
	DeviceID   string `json:"device_id" binding:"required"`
	Platform   string `json:"platform" binding:"required"`
	PushToken  string `json:"push_token" binding:"required"`
	AppVersion string `json:"app_version"`
	DeviceName string `json:"device_name"`
}
