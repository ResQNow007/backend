package postgres

import (
	"context"
	"errors"
	"fmt"
	"time"

	"notification-service/internal/domain/entity"
	derr "notification-service/internal/domain/errors"

	"gorm.io/gorm"
	"gorm.io/gorm/clause"
)

type DeviceRepositoryImpl struct {
	db *gorm.DB
}

func NewDeviceRepository(db *gorm.DB) entity.DeviceRepository {
	return &DeviceRepositoryImpl{
		db: db,
	}
}

// Register creates a new device or updates an existing device atomically
// identified by the combination of user_id and device_id, and ensures
// the push_token is not left active on stale device registrations.
func (r *DeviceRepositoryImpl) Register(
	ctx context.Context,
	device *entity.UserDevice,
) error {
	if device == nil {
		return errors.New("device cannot be nil")
	}

	now := time.Now().UTC()
	device.IsActive = true
	device.LastSeenAt = &now

	return r.db.WithContext(ctx).Transaction(func(tx *gorm.DB) error {
		if device.PushToken != "" {
			if err := tx.Model(&entity.UserDevice{}).
				Where("push_token = ? AND is_active = ? AND NOT (user_id = ? AND device_id = ?)",
					device.PushToken, true, device.UserID, device.DeviceID).
				Updates(map[string]interface{}{
					"is_active":  false,
					"updated_at": now,
				}).Error; err != nil {
				return fmt.Errorf("failed to deactivate stale devices for token: %w", err)
			}
		}

		if err := tx.Clauses(clause.OnConflict{
			Columns: []clause.Column{{Name: "user_id"}, {Name: "device_id"}},
			DoUpdates: clause.Assignments(map[string]interface{}{
				"platform":     device.Platform,
				"push_token":   device.PushToken,
				"app_version":  device.AppVersion,
				"device_name":  device.DeviceName,
				"is_active":    true,
				"last_seen_at": now,
				"updated_at":   now,
			}),
		}).Create(device).Error; err != nil {
			return fmt.Errorf("failed to register device: %w", err)
		}

		var persisted entity.UserDevice
		if err := tx.Where("user_id = ? AND device_id = ?", device.UserID, device.DeviceID).
			First(&persisted).Error; err != nil {
			return fmt.Errorf("failed to reload registered device: %w", err)
		}
		*device = persisted
		return nil
	})
}

// Deactivate deactivates a device belonging to a user.
func (r *DeviceRepositoryImpl) Deactivate(
	ctx context.Context,
	userID string,
	deviceID string,
) error {
	result := r.db.WithContext(ctx).
		Model(&entity.UserDevice{}).
		Where("user_id = ? AND device_id = ?", userID, deviceID).
		Updates(map[string]interface{}{
			"is_active":  false,
			"updated_at": time.Now().UTC(),
		})

	if result.Error != nil {
		return fmt.Errorf("failed to deactivate device: %w", result.Error)
	}

	if result.RowsAffected == 0 {
		return derr.ErrDeviceNotFound
	}

	return nil
}

// DeactivateByToken deactivates all devices using the given push token.
func (r *DeviceRepositoryImpl) DeactivateByToken(
	ctx context.Context,
	pushToken string,
) error {
	result := r.db.WithContext(ctx).
		Model(&entity.UserDevice{}).
		Where("push_token = ?", pushToken).
		Updates(map[string]interface{}{
			"is_active":  false,
			"updated_at": time.Now().UTC(),
		})

	if result.Error != nil {
		return fmt.Errorf("failed to deactivate device by token: %w", result.Error)
	}

	return nil
}

// Delete permanently removes a device.
func (r *DeviceRepositoryImpl) Delete(
	ctx context.Context,
	userID string,
	deviceID string,
) error {
	result := r.db.WithContext(ctx).
		Where("user_id = ? AND device_id = ?", userID, deviceID).
		Delete(&entity.UserDevice{})

	if result.Error != nil {
		return fmt.Errorf("failed to delete device: %w", result.Error)
	}

	if result.RowsAffected == 0 {
		return derr.ErrDeviceNotFound
	}

	return nil
}

// FindByUserID returns all devices belonging to a user.
func (r *DeviceRepositoryImpl) FindByUserID(
	ctx context.Context,
	userID string,
) ([]*entity.UserDevice, error) {
	var devices []*entity.UserDevice

	err := r.db.WithContext(ctx).
		Where("user_id = ?", userID).
		Order("last_seen_at DESC").
		Find(&devices).Error

	if err != nil {
		return nil, fmt.Errorf("failed to find devices by user id: %w", err)
	}

	return devices, nil
}

// FindByDeviceID returns a specific device belonging to a user.
func (r *DeviceRepositoryImpl) FindByDeviceID(
	ctx context.Context,
	userID string,
	deviceID string,
) (*entity.UserDevice, error) {
	var device entity.UserDevice

	err := r.db.WithContext(ctx).
		Where("user_id = ? AND device_id = ?", userID, deviceID).
		First(&device).Error

	if errors.Is(err, gorm.ErrRecordNotFound) {
		return nil, derr.ErrDeviceNotFound
	}

	if err != nil {
		return nil, fmt.Errorf("failed to find device: %w", err)
	}

	return &device, nil
}

// FindActiveByUserID returns all active devices belonging to a user.
func (r *DeviceRepositoryImpl) FindActiveByUserID(
	ctx context.Context,
	userID string,
) ([]*entity.UserDevice, error) {
	var devices []*entity.UserDevice

	err := r.db.WithContext(ctx).
		Where("user_id = ? AND is_active = ?", userID, true).
		Order("last_seen_at DESC").
		Find(&devices).Error

	if err != nil {
		return nil, fmt.Errorf("failed to find active devices by user id: %w", err)
	}

	return devices, nil
}

// FindActiveByUserIDs returns active devices grouped by user ID.
func (r *DeviceRepositoryImpl) FindActiveByUserIDs(
	ctx context.Context,
	userIDs []string,
) (map[string][]*entity.UserDevice, error) {
	result := make(map[string][]*entity.UserDevice)

	if len(userIDs) == 0 {
		return result, nil
	}

	var devices []*entity.UserDevice

	err := r.db.WithContext(ctx).
		Where("user_id IN ? AND is_active = ?", userIDs, true).
		Order("last_seen_at DESC").
		Find(&devices).Error

	if err != nil {
		return nil, fmt.Errorf("failed to find active devices by user ids: %w", err)
	}

	for _, device := range devices {
		result[device.UserID] = append(
			result[device.UserID],
			device,
		)
	}

	return result, nil
}

// FindAllActiveUserIDs returns distinct user IDs that have at least one active device.
func (r *DeviceRepositoryImpl) FindAllActiveUserIDs(ctx context.Context) ([]string, error) {
	var userIDs []string
	err := r.db.WithContext(ctx).
		Model(&entity.UserDevice{}).
		Where("is_active = ?", true).
		Distinct("user_id").
		Pluck("user_id", &userIDs).Error
	if err != nil {
		return nil, fmt.Errorf("failed to find all active user ids: %w", err)
	}
	return userIDs, nil
}
