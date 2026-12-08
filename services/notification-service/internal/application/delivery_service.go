package application

import (
	"context"
	"fmt"
	"time"

	"notification-service/internal/domain/entity"
	derr "notification-service/internal/domain/entity"

	"notification-service/internal/queue"

	"github.com/google/uuid"
)

type DeliveryService struct {
	queue queue.JobQueue
}

func NewDeliveryService(q queue.JobQueue) *DeliveryService {
	return &DeliveryService{
		queue: q,
	}
}

func (s *DeliveryService) ScheduleDelivery(
	ctx context.Context,
	notification *entity.Notification,
	device *entity.UserDevice,
	ackFunc func(ctx context.Context) error,
) error {
	deliveryID := uuid.New().String()
	delivery := &entity.Delivery{
		ID:             deliveryID,
		NotificationID: notification.ID,
		DeviceID:       device.DeviceID,
		Provider:       string(device.Platform),
		Status:         derr.DeliveryStatusPending,
		Attempts:       0,
		CreatedAt:      time.Now().UTC(),
	}

	job := queue.DeliveryJob{
		DeliveryID:       delivery.ID,
		NotificationID:   notification.ID,
		EventID:          notification.EventID,
		UserID:           notification.UserID,
		Device:           device,
		Title:            notification.Title,
		Body:             notification.Body,
		Data:             notification.Data,
		NotificationType: notification.Type,
		Attempts:         0,
		EnqueuedAt:       time.Now().UTC(),
		AckFunc:          ackFunc,
	}

	if err := s.queue.Enqueue(ctx, job); err != nil {
		return fmt.Errorf("failed to enqueue delivery job: %w", err)
	}

	return nil
}
