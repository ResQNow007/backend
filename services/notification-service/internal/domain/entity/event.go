package entity

import (
	"fmt"
	derr "notification-service/internal/domain/errors"
	"time"
)

type TargetType string

const (
	TargetTypeUser      TargetType = "USER"
	TargetTypeResponder TargetType = "RESPONDER"
	TargetTypeDriver    TargetType = "DRIVER"
	TargetTypeStore     TargetType = "STORE"
	TargetTypeRole      TargetType = "ROLE"
	TargetTypeCity      TargetType = "CITY"
	TargetTypeAllUsers  TargetType = "ALL_USERS"
	TargetTypeSegment   TargetType = "SEGMENT"
	TargetTypeTopic     TargetType = "TOPIC"
	TargetTypeCampaign  TargetType = "CAMPAIGN"
)

type Actor struct {
	UserID string `json:"user_id"`
	Role   string `json:"role"`
}

type Target struct {
	Type         TargetType `json:"type"`
	UserIDs      []string   `json:"user_ids,omitempty"`
	ResponderIDs []string   `json:"responder_ids,omitempty"`
	DriverIDs    []string   `json:"driver_ids,omitempty"`
	StoreIDs     []string   `json:"store_ids,omitempty"`
	Roles        []string   `json:"roles,omitempty"`
	City         string     `json:"city,omitempty"`
	Topic        string     `json:"topic,omitempty"`
}

type EventEnvelope struct {
	EventID    string         `json:"event_id"`
	EventType  string         `json:"event_type"`
	Version    int            `json:"version"`
	Producer   string         `json:"producer"`
	OccurredAt time.Time      `json:"occurred_at"`
	Actor      *Actor         `json:"actor,omitempty"`
	Target     Target         `json:"target"`
	Data       map[string]any `json:"data"`
}

func (e *EventEnvelope) Validate() error {
	if e.EventID == "" {
		return fmt.Errorf("%w: missing event_id", derr.ErrInvalidEventPayload)
	}
	if e.EventType == "" {
		return fmt.Errorf("%w: missing event_type", derr.ErrInvalidEventPayload)
	}
	if e.Producer == "" {
		return fmt.Errorf("%w: missing producer", derr.ErrInvalidEventPayload)
	}
	if e.Target.Type == "" {
		return fmt.Errorf("%w: missing target.type", derr.ErrInvalidEventPayload)
	}
	return nil
}
