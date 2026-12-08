package entity

import (
	"strings"
	"time"
)

type NotificationPreferences struct {
	UserID           string    `gorm:"type:uuid;primaryKey" json:"user_id"`
	IncidentUpdates  bool      `gorm:"not null;default:true" json:"incident_updates"`
	DispatchAlerts   bool      `gorm:"not null;default:true" json:"dispatch_alerts"`
	ResponderUpdates bool      `gorm:"not null;default:true" json:"responder_updates"`
	SystemAlerts     bool      `gorm:"not null;default:true" json:"system_alerts"`
	UpdatedAt        time.Time `gorm:"not null;autoUpdateTime" json:"updated_at"`
}

func (NotificationPreferences) TableName() string {
	return "notification_preferences"
}

// DefaultPreferences creates the default notification preferences for a user.
func DefaultPreferences(userID string) *NotificationPreferences {
	return &NotificationPreferences{
		UserID:           userID,
		IncidentUpdates:  true,
		DispatchAlerts:   true,
		ResponderUpdates: true,
		SystemAlerts:     true,
		UpdatedAt:        time.Now().UTC(),
	}
}

// Allows checks whether the user's preferences allow the given event type.
func (p *NotificationPreferences) Allows(eventType string) bool {
	if p == nil {
		return false
	}

	lower := strings.ToLower(strings.TrimSpace(eventType))

	switch {
	case strings.HasPrefix(lower, "incident."):
		return p.IncidentUpdates
	case strings.HasPrefix(lower, "dispatch."), strings.HasPrefix(lower, "sos."):
		return p.DispatchAlerts
	case strings.HasPrefix(lower, "responder."):
		return p.ResponderUpdates
	case strings.HasPrefix(lower, "system."),
		strings.HasPrefix(lower, "auth."),
		strings.HasPrefix(lower, "account."):
		return p.SystemAlerts
	default:
		return true
	}
}
