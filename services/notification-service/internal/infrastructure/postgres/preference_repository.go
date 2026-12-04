package postgres

import (
	"context"
	"errors"
	"fmt"
	"time"

	"notification-service/internal/domain/entity"

	"gorm.io/gorm"
)

type PreferenceRepository struct {
	db *gorm.DB
}

func NewPreferenceRepository(db *gorm.DB) entity.PreferenceRepository {
	return &PreferenceRepository{
		db: db,
	}
}

// GetByUserID returns the notification preferences of a user.
// If the user does not have preferences yet, default preferences are returned.
func (r *PreferenceRepository) GetByUserID(
	ctx context.Context,
	userID string,
) (*entity.NotificationPreferences, error) {
	var preferences entity.NotificationPreferences

	err := r.db.WithContext(ctx).
		Where("user_id = ?", userID).
		First(&preferences).Error

	if errors.Is(err, gorm.ErrRecordNotFound) {
		return entity.DefaultPreferences(userID), nil
	}

	if err != nil {
		return nil, fmt.Errorf(
			"failed to get notification preferences for user %s: %w",
			userID,
			err,
		)
	}

	return &preferences, nil
}

// Upsert creates or updates the notification preferences of a user.
func (r *PreferenceRepository) Upsert(
	ctx context.Context,
	pref *entity.NotificationPreferences,
) error {
	if pref == nil {
		return errors.New("notification preferences cannot be nil")
	}

	pref.UpdatedAt = time.Now().UTC()

	var existing entity.NotificationPreferences

	err := r.db.WithContext(ctx).
		Where("user_id = ?", pref.UserID).
		First(&existing).Error

	switch {
	case err == nil:
		existing.IncidentUpdates = pref.IncidentUpdates
		existing.DispatchAlerts = pref.DispatchAlerts
		existing.ResponderUpdates = pref.ResponderUpdates
		existing.SystemAlerts = pref.SystemAlerts
		existing.UpdatedAt = pref.UpdatedAt

		if err := r.db.WithContext(ctx).Save(&existing).Error; err != nil {
			return fmt.Errorf("failed to update notification preferences: %w", err)
		}

		*pref = existing
		return nil

	case errors.Is(err, gorm.ErrRecordNotFound):
		// Preferences do not exist yet.

	default:
		return fmt.Errorf("failed to find notification preferences: %w", err)
	}

	if err := r.db.WithContext(ctx).Create(pref).Error; err != nil {
		return fmt.Errorf("failed to create notification preferences: %w", err)
	}

	return nil
}
