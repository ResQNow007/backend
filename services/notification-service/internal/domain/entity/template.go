package entity

import "time"

type NotificationTemplate struct {
	ID            string    `gorm:"type:uuid;primaryKey;default:gen_random_uuid()" json:"id"`
	Type          string    `gorm:"type:varchar(100);not null;index" json:"type"`
	Locale        string    `gorm:"type:varchar(10);not null;index" json:"locale"`
	TitleTemplate string    `gorm:"type:text;not null" json:"title_template"`
	BodyTemplate  string    `gorm:"type:text;not null" json:"body_template"`
	IsActive      bool      `gorm:"not null;default:true;index" json:"is_active"`
	Version       int       `gorm:"not null;default:1" json:"version"`
	CreatedAt     time.Time `gorm:"not null;autoCreateTime" json:"created_at"`
	UpdatedAt     time.Time `gorm:"not null;autoUpdateTime" json:"updated_at"`
}

func (NotificationTemplate) TableName() string {
	return "notification_templates"
}
