package entity

import (
	"context"
)

type DeviceRepository interface {
	Register(ctx context.Context, device *UserDevice) error
	Deactivate(ctx context.Context, userID, deviceID string) error
	DeactivateByToken(ctx context.Context, pushToken string) error
	Delete(ctx context.Context, userID, deviceID string) error
	FindByUserID(ctx context.Context, userID string) ([]*UserDevice, error)
	FindByDeviceID(ctx context.Context, userID, deviceID string) (*UserDevice, error)
	FindActiveByUserID(ctx context.Context, userID string) ([]*UserDevice, error)
	FindActiveByUserIDs(ctx context.Context, userIDs []string) (map[string][]*UserDevice, error)
	FindAllActiveUserIDs(ctx context.Context) ([]string, error)
}

type PreferenceRepository interface {
	GetByUserID(ctx context.Context, userID string) (*NotificationPreferences, error)
	Upsert(ctx context.Context, pref *NotificationPreferences) error
}

type TemplateRepository interface {
	FindByTypeAndLocale(ctx context.Context, templateType, locale string) (*NotificationTemplate, error)
	Upsert(ctx context.Context, template *NotificationTemplate) error
	SeedDefaultTemplates(ctx context.Context) error
}

type NotificationRepository interface {
	CreateIdempotent(ctx context.Context, notification *Notification) (bool, error)
	UpdateStatus(ctx context.Context, id string, status NotificationStatus) error
	FindByUserID(ctx context.Context, userID string, limit, offset int) ([]*Notification, error)
}
