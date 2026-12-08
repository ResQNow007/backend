package postgres

import (
	"context"
	"fmt"

	"notification-service/internal/domain/entity"
	"notification-service/internal/infrastructure/logger"

	"gorm.io/driver/postgres"
	"gorm.io/gorm"
)

func InitDB(dsn string) (*gorm.DB, error) {
	db, err := gorm.Open(postgres.Open(dsn), &gorm.Config{})
	if err != nil {
		logger.Error("Database connection error")
		return nil, err
	}

	if err := AutoMigrate(db); err != nil {
		return nil, fmt.Errorf("auto migrate failed: %w", err)
	}

	if err := SeedDefaultData(db); err != nil {
		return nil, fmt.Errorf("seed default data failed: %w", err)
	}

	return db, nil
}

func AutoMigrate(db *gorm.DB) error {
	if err := deduplicateUserDevices(db); err != nil {
		return fmt.Errorf("deduplicate user devices failed: %w", err)
	}

	return db.AutoMigrate(
		&entity.UserDevice{},
		&entity.NotificationPreferences{},
		&entity.NotificationTemplate{},
		&entity.Notification{},
	)
}

// deduplicateUserDevices removes duplicate (user_id, device_id) rows before AutoMigrate
// creates the unique index, keeping the most recently seen/updated record.
func deduplicateUserDevices(db *gorm.DB) error {
	if !db.Migrator().HasTable(&entity.UserDevice{}) {
		return nil
	}

	return db.Exec(`
		DELETE FROM user_device
		WHERE id IN (
			SELECT id FROM (
				SELECT id,
					ROW_NUMBER() OVER (
						PARTITION BY user_id, device_id
						ORDER BY is_active DESC, last_seen_at DESC NULLS LAST, updated_at DESC, created_at DESC, id DESC
					) AS rn
				FROM user_device
			) ranked
			WHERE rn > 1
		)
	`).Error
}

func SeedDefaultData(db *gorm.DB) error {
	templateRepository := NewTemplateRepository(db)

	if err := templateRepository.SeedDefaultTemplates(context.Background()); err != nil {
		return fmt.Errorf("failed to seed notification templates: %w", err)
	}

	return nil
}
