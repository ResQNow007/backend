package application

import (
	"context"
	"fmt"
	"notification-service/internal/domain/entity"
	"sync/atomic"
	"time"

	"github.com/google/uuid"
)

type EventProcessor struct {
	targetResolver  *TargetResolver
	prefService     *PreferenceService
	templateService *TemplateService
	deliveryService *DeliveryService
	retryService    *RetryService
	notifRepo       entity.NotificationRepository
}

func NewEventProcessor(
	targetResolver *TargetResolver,
	prefService *PreferenceService,
	templateService *TemplateService,
	deliveryService *DeliveryService,
	retryService *RetryService,
	notifRepo entity.NotificationRepository,
) *EventProcessor {
	return &EventProcessor{
		targetResolver:  targetResolver,
		prefService:     prefService,
		templateService: templateService,
		deliveryService: deliveryService,
		retryService:    retryService,
		notifRepo:       notifRepo,
	}
}

func (p *EventProcessor) ProcessEvent(ctx context.Context, event entity.EventEnvelope, ackFunc func(ctx context.Context) error) error {
	if err := event.Validate(); err != nil {
		if p.retryService != nil {
			_ = p.retryService.SendToDLQ(ctx, DLQMessage{
				OriginalEventID: event.EventID,
				EventType:       event.EventType,
				ErrorCode:       "INVALID_PAYLOAD",
				ErrorMessage:    err.Error(),
				Attempts:        1,
				FailedAt:        time.Now().UTC(),
			})
		}
		if ackFunc != nil {
			_ = ackFunc(ctx)
		}
		return err
	}

	locale := "fr"
	if event.Data != nil {
		if l, ok := event.Data["locale"].(string); ok && l != "" {
			locale = l
		}
	}

	resolvedTargets, err := p.targetResolver.Resolve(ctx, event.Target)
	if err != nil {
		if ackFunc != nil {
			_ = ackFunc(ctx)
		}
		return nil
	}

	type pendingDispatch struct {
		notification *entity.Notification
		device       *entity.UserDevice
	}
	var jobs []pendingDispatch
	seenUsers := make(map[string]struct{}, len(resolvedTargets))
	seenPushTokens := make(map[string]struct{})

	for _, target := range resolvedTargets {
		if _, dup := seenUsers[target.UserID]; dup {
			continue
		}
		seenUsers[target.UserID] = struct{}{}

		// 1. Check user preferences
		allowed, err := p.prefService.CanNotify(ctx, target.UserID, event.EventType)
		if err != nil || !allowed {
			continue
		}

		// 2. Render localized template
		rendered, err := p.templateService.Render(ctx, event.EventType, locale, event.Data)
		if err != nil {
			rendered = &RenderedNotification{
				Title: event.EventType,
				Body:  "Notification",
			}
		}

		// 3. Persist notification idempotently (UNIQUE(event_id, user_id))
		status := entity.NotificationStatusProcessing
		if len(target.Devices) == 0 {
			status = entity.NotificationStatusSent
		}

		notification := &entity.Notification{
			ID:        uuid.New().String(),
			EventID:   event.EventID,
			UserID:    target.UserID,
			Type:      event.EventType,
			Title:     rendered.Title,
			Body:      rendered.Body,
			Data:      event.Data,
			Status:    status,
			CreatedAt: time.Now().UTC(),
		}

		if p.notifRepo != nil {
			created, err := p.notifRepo.CreateIdempotent(ctx, notification)
			if err != nil {
				return fmt.Errorf("failed to persist notification for user %s: %w", target.UserID, err)
			}
			if !created {
				// Duplicate event for this user: skip push delivery (idempotent)
				continue
			}
		}

		for _, device := range target.Devices {
			if !device.IsActive || device.PushToken == "" {
				continue
			}
			if _, dup := seenPushTokens[device.PushToken]; dup {
				continue
			}
			seenPushTokens[device.PushToken] = struct{}{}
			jobs = append(jobs, pendingDispatch{
				notification: notification,
				device:       device,
			})
		}
	}

	if len(jobs) == 0 {
		if ackFunc != nil {
			_ = ackFunc(ctx)
		}
		return nil
	}

	var remaining atomic.Int64
	remaining.Store(int64(len(jobs)))

	var jobAck func(ctx context.Context) error
	if ackFunc != nil {
		jobAck = func(ackCtx context.Context) error {
			if remaining.Add(-1) == 0 {
				return ackFunc(ackCtx)
			}
			return nil
		}
	}

	for _, j := range jobs {
		if err := p.deliveryService.ScheduleDelivery(ctx, j.notification, j.device, jobAck); err != nil {
			return fmt.Errorf("failed to schedule delivery for device %s: %w", j.device.DeviceID, err)
		}
	}

	return nil
}
