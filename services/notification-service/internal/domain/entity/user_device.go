package entity

import (
	"strings"
	"time"
)

type Platform string

const (
	PlatformAndroid Platform = "android"
	PlatformIOS     Platform = "ios"
	PlatformWeb     Platform = "web"
)

func ParsePlatform(p string) Platform {
	switch strings.ToLower(strings.TrimSpace(p)) {
	case "android":
		return PlatformAndroid
	case "ios":
		return PlatformIOS
	case "web":
		return PlatformWeb
	default:
		return Platform(p)
	}
}

type UserDevice struct {
	ID         string     `gorm:"type:uuid;primaryKey;default:gen_random_uuid()" json:"id"`
	UserID     string     `gorm:"type:uuid;not null;index;uniqueIndex:idx_user_device_user_device" json:"user_id"`
	DeviceID   string     `gorm:"type:varchar(255);not null;index;uniqueIndex:idx_user_device_user_device" json:"device_id"`
	Platform   Platform   `gorm:"type:varchar(20);not null" json:"platform"`
	PushToken  string     `gorm:"type:text;not null" json:"push_token"`
	AppVersion string     `gorm:"type:varchar(50)" json:"app_version,omitempty"`
	DeviceName string     `gorm:"type:varchar(255)" json:"device_name,omitempty"`
	IsActive   bool       `gorm:"not null;default:true;index" json:"is_active"`
	LastSeenAt *time.Time `gorm:"index" json:"last_seen_at,omitempty"`
	CreatedAt  time.Time  `gorm:"not null;autoCreateTime" json:"created_at"`
	UpdatedAt  time.Time  `gorm:"not null;autoUpdateTime" json:"updated_at"`
}

func (ud *UserDevice) TableName() string {
	return "user_device"
}
