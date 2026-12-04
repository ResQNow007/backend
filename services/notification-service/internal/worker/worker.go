package worker

import (
	"context"
	"fmt"
	"time"

	"notification-service/configs"
	"notification-service/internal/application"
	"notification-service/internal/domain/entity"
	"notification-service/internal/infrastructure/push"
	"notification-service/internal/queue"
)

type Worker struct {
	id           int
	deviceRepo   entity.DeviceRepository
	router       *push.ProviderRouter
	retryService *application.RetryService
	retryCfg     configs.RetryConfig
}

func NewWorker(
	id int,
	deviceRepo entity.DeviceRepository,
	router *push.ProviderRouter,
	retryService *application.RetryService,
	retryCfg configs.RetryConfig,
) *Worker {
	return &Worker{
		id:           id,
		deviceRepo:   deviceRepo,
		router:       router,
		retryService: retryService,
		retryCfg:     retryCfg,
	}
}

func (w *Worker) Process(ctx context.Context, job queue.DeliveryJob) error {
	platform := job.Device.Platform

	provider, err := w.router.Resolve(platform)
	if err != nil {
		w.handlePermanentFailure(ctx, job, fmt.Sprintf("unsupported platform: %v", platform), "UNSUPPORTED_PLATFORM")
		return err
	}

	pushNotification := entity.PushNotification{
		NotificationID: job.NotificationID,
		DeliveryID:     job.DeliveryID,
		DeviceID:       job.Device.DeviceID,
		PushToken:      job.Device.PushToken,
		Platform:       job.Device.Platform,
		Title:          job.Title,
		Body:           job.Body,
		Data:           job.Data,
		IdempotencyKey: job.DeliveryID,
	}

	// External push timeout context
	pushCtx, cancel := context.WithTimeout(ctx, 10*time.Second)
	defer cancel()

	result, pushErr := provider.Send(pushCtx, pushNotification)

	if pushErr != nil && result == nil {
		errMsg := pushErr.Error()
		result = &entity.SendResult{
			Success:      false,
			IsPermanent:  false,
			ErrorMessage: &errMsg,
		}
	}

	if result.Success {
		if job.AckFunc != nil {
			_ = job.AckFunc(ctx)
		}
		return nil
	}

	// Failure handling
	var lastErr string
	if result.ErrorMessage != nil {
		lastErr = *result.ErrorMessage
	} else if pushErr != nil {
		lastErr = pushErr.Error()
	} else {
		lastErr = "unknown push error"
	}

	if result.IsInvalidToken {
		// Permanent invalid token -> deactivate device & mark delivery invalid
		_ = w.deviceRepo.Deactivate(ctx, job.UserID, job.Device.DeviceID)

		if job.AckFunc != nil {
			_ = job.AckFunc(ctx)
		}
		return nil
	}

	if result.IsPermanent {
		w.handlePermanentFailure(ctx, job, lastErr, "PERMANENT_PUSH_ERROR")
		if job.AckFunc != nil {
			_ = job.AckFunc(ctx)
		}
		return nil
	}

	// Transient error -> Retry or DLQ
	nextAttempt := job.Attempts + 1
	if nextAttempt < w.retryCfg.MaxAttempts {
		backoff := w.retryService.CalculateBackoff(nextAttempt)
		nextExec := time.Now().UTC().Add(backoff)

		_ = w.retryService.ScheduleRetry(ctx, application.RetryMessage{
			DeliveryID:        job.DeliveryID,
			NotificationID:    job.NotificationID,
			EventID:           job.EventID,
			UserID:            job.UserID,
			DeviceID:          job.Device.DeviceID,
			PushToken:         job.Device.PushToken,
			Platform:          string(job.Device.Platform),
			Title:             job.Title,
			Body:              job.Body,
			Data:              job.Data,
			NotificationType:  job.NotificationType,
			Attempts:          nextAttempt,
			LastError:         lastErr,
			NextExecutionTime: nextExec,
		})

	} else {

		_ = w.retryService.SendToDLQ(ctx, application.DLQMessage{
			OriginalEventID: job.EventID,
			EventType:       job.NotificationType,
			ErrorCode:       "MAX_RETRIES_EXCEEDED",
			ErrorMessage:    lastErr,
			Attempts:        nextAttempt,
			FailedAt:        time.Now().UTC(),
			DeliveryID:      job.DeliveryID,
			NotificationID:  job.NotificationID,
			UserID:          job.UserID,
		})

	}

	if job.AckFunc != nil {
		_ = job.AckFunc(ctx)
	}

	return nil
}

func (w *Worker) handlePermanentFailure(ctx context.Context, job queue.DeliveryJob, errMsg, errCode string) {

	_ = w.retryService.SendToDLQ(ctx, application.DLQMessage{
		OriginalEventID: job.EventID,
		EventType:       job.NotificationType,
		ErrorCode:       errCode,
		ErrorMessage:    errMsg,
		Attempts:        job.Attempts + 1,
		FailedAt:        time.Now().UTC(),
		DeliveryID:      job.DeliveryID,
		NotificationID:  job.NotificationID,
		UserID:          job.UserID,
	})

}
