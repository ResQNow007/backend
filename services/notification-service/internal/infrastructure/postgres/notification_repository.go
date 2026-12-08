package postgres

import (
	"context"
	"fmt"

	"notification-service/internal/domain/entity"

	"gorm.io/gorm"
	"gorm.io/gorm/clause"
)

type NotificationRepository struct {
	db *gorm.DB
}

func NewNotificationRepository(db *gorm.DB) entity.NotificationRepository {
	return &NotificationRepository{db: db}
}

// CreateIdempotent inserts a notification only if (event_id, user_id) does not already exist.
// Returns (true, nil) if inserted, (false, nil) if it was a duplicate.
func (r *NotificationRepository) CreateIdempotent(
	ctx context.Context,
	notification *entity.Notification,
) (bool, error) {
	if notification == nil {
		return false, fmt.Errorf("notification cannot be nil")
	}

	res := r.db.WithContext(ctx).
		Clauses(clause.OnConflict{
			Columns:   []clause.Column{{Name: "event_id"}, {Name: "user_id"}},
			DoNothing: true,
		}).
		Create(notification)

	if res.Error != nil {
		return false, fmt.Errorf("failed to persist notification: %w", res.Error)
	}

	return res.RowsAffected > 0, nil
}

func (r *NotificationRepository) UpdateStatus(
	ctx context.Context,
	id string,
	status entity.NotificationStatus,
) error {
	if err := r.db.WithContext(ctx).
		Model(&entity.Notification{}).
		Where("id = ?", id).
		Update("status", status).Error; err != nil {
		return fmt.Errorf("failed to update notification status: %w", err)
	}
	return nil
}

func (r *NotificationRepository) FindByUserID(
	ctx context.Context,
	userID string,
	limit, offset int,
) ([]*entity.Notification, error) {
	if limit <= 0 || limit > 100 {
		limit = 20
	}
	if offset < 0 {
		offset = 0
	}

	var notifications []*entity.Notification
	err := r.db.WithContext(ctx).
		Where("user_id = ?", userID).
		Order("created_at DESC").
		Limit(limit).
		Offset(offset).
		Find(&notifications).Error

	if err != nil {
		return nil, fmt.Errorf("failed to list notifications for user %s: %w", userID, err)
	}

	return notifications, nil
}
