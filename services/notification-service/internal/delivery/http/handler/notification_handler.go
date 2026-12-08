package handler

import (
	"context"
	"fmt"
	"net/http"
	"strconv"
	"time"

	"notification-service/internal/application"
	"notification-service/internal/delivery/http/dto/request"
	"notification-service/internal/domain/entity"
	"notification-service/internal/infrastructure/push"
	"notification-service/pkg/response"

	"github.com/gin-gonic/gin"
	"github.com/google/uuid"
)

type NotificationHandler struct {
	eventProcessor *application.EventProcessor
	providerRouter *push.ProviderRouter
	deviceRepo     entity.DeviceRepository
	notifRepo      entity.NotificationRepository
}

func NewNotificationHandler(
	eventProcessor *application.EventProcessor,
	providerRouter *push.ProviderRouter,
	deviceRepo entity.DeviceRepository,
	notifRepo entity.NotificationRepository,
) *NotificationHandler {
	return &NotificationHandler{
		eventProcessor: eventProcessor,
		providerRouter: providerRouter,
		deviceRepo:     deviceRepo,
		notifRepo:      notifRepo,
	}
}

// ListMy returns the authenticated user's notification history.
func (h *NotificationHandler) ListMy(c *gin.Context) {
	userID, ok := mustClient(c)
	if !ok {
		return
	}
	if h.notifRepo == nil {
		response.Error(c, http.StatusServiceUnavailable, "SERVICE_UNAVAILABLE", "notification repository is not configured")
		return
	}

	limit, _ := strconv.Atoi(c.DefaultQuery("limit", "20"))
	offset, _ := strconv.Atoi(c.DefaultQuery("offset", "0"))

	items, err := h.notifRepo.FindByUserID(c.Request.Context(), userID.String(), limit, offset)
	if err != nil {
		response.InternalServerError(c, "FETCH_NOTIFICATIONS_FAILED", "failed to fetch notification history")
		return
	}

	response.OK(c, "NOTIFICATIONS_LISTED", items)
}

// SendEvent simulates receiving a Kafka event and processes it through the entire pipeline.
func (h *NotificationHandler) SendEvent(c *gin.Context) {
	if h.eventProcessor == nil {
		response.Error(c, http.StatusServiceUnavailable, "SERVICE_UNAVAILABLE", "event processor is not configured")
		return
	}

	var req request.SendEventRequest
	if err := c.ShouldBindJSON(&req); err != nil {
		response.BadRequest(c, "INVALID_REQUEST_BODY", err.Error())
		return
	}

	envelope := req.ToEventEnvelope()

	if err := h.eventProcessor.ProcessEvent(c.Request.Context(), envelope, nil); err != nil {
		response.InternalServerError(c, "EVENT_PROCESSING_FAILED", err.Error())
		return
	}

	response.OK(c, "EVENT_PROCESSED", gin.H{
		"event_id":    envelope.EventID,
		"event_type":  envelope.EventType,
		"producer":    envelope.Producer,
		"occurred_at": envelope.OccurredAt,
		"message":     "Event successfully injected and queued for delivery",
	})
}

// SendDirect sends a push notification directly via the push provider (bypassing Kafka and event templates).
func (h *NotificationHandler) SendDirect(c *gin.Context) {
	if h.providerRouter == nil {
		response.Error(c, http.StatusServiceUnavailable, "SERVICE_UNAVAILABLE", "provider router is not configured")
		return
	}

	var req request.SendDirectPushRequest
	if err := c.ShouldBindJSON(&req); err != nil {
		response.BadRequest(c, "INVALID_REQUEST_BODY", err.Error())
		return
	}

	if req.PushToken == "" && req.UserID == "" && req.Topic == "" {
		response.BadRequest(c, "INVALID_REQUEST", "either push_token, user_id, or topic must be provided")
		return
	}

	// Case 1: Direct token or topic provided
	if req.PushToken != "" || req.Topic != "" {
		platform := entity.ParsePlatform(req.Platform)
		if platform == "" {
			platform = entity.PlatformAndroid
		}

		provider, err := h.providerRouter.Resolve(platform)
		if err != nil {
			response.BadRequest(c, "UNSUPPORTED_PLATFORM", fmt.Sprintf("unsupported platform: %v", platform))
			return
		}

		deliveryID := uuid.New().String()
		pushNotification := entity.PushNotification{
			NotificationID: uuid.New().String(),
			DeliveryID:     deliveryID,
			PushToken:      req.PushToken,
			Platform:       platform,
			Title:          req.Title,
			Body:           req.Body,
			Data:           req.Data,
			Sound:          req.Sound,
			Topic:          req.Topic,
			IdempotencyKey: deliveryID,
		}

		ctx, cancel := contextWithTimeout(c.Request.Context(), 10*time.Second)
		defer cancel()

		result, pushErr := provider.Send(ctx, pushNotification)
		if pushErr != nil && result == nil {
			errMsg := pushErr.Error()
			result = &entity.SendResult{
				Success:      false,
				IsPermanent:  false,
				ErrorMessage: &errMsg,
			}
		}

		if result != nil && !result.Success {
			errMsg := "push notification failed"
			if result.ErrorMessage != nil {
				errMsg = *result.ErrorMessage
			}
			response.ErrorWithData(c, http.StatusBadGateway, "PUSH_FAILED", errMsg, gin.H{
				"provider": provider.Name(),
				"result":   result,
			})
			return
		}

		response.OK(c, "PUSH_SENT", gin.H{
			"provider": provider.Name(),
			"result":   result,
		})
		return
	}

	// Case 2: Send to all active devices of a user_id
	if h.deviceRepo == nil {
		response.Error(c, http.StatusServiceUnavailable, "SERVICE_UNAVAILABLE", "device repository is not configured")
		return
	}

	devices, err := h.deviceRepo.FindActiveByUserID(c.Request.Context(), req.UserID)
	if err != nil {
		response.InternalServerError(c, "FETCH_DEVICES_FAILED", fmt.Sprintf("failed to fetch user devices: %v", err))
		return
	}

	if len(devices) == 0 {
		response.NotFound(c, "NO_ACTIVE_DEVICES", "no active devices found for the specified user_id")
		return
	}

	type deviceResult struct {
		DeviceID string             `json:"device_id"`
		Platform entity.Platform    `json:"platform"`
		Success  bool               `json:"success"`
		Result   *entity.SendResult `json:"result,omitempty"`
		Error    string             `json:"error,omitempty"`
	}

	results := make([]deviceResult, 0, len(devices))
	successCount := 0
	failureCount := 0
	seenTokens := make(map[string]struct{}, len(devices))

	for _, device := range devices {
		if !device.IsActive || device.PushToken == "" {
			continue
		}
		if _, dup := seenTokens[device.PushToken]; dup {
			continue
		}
		seenTokens[device.PushToken] = struct{}{}

		provider, err := h.providerRouter.Resolve(device.Platform)
		if err != nil {
			failureCount++
			results = append(results, deviceResult{
				DeviceID: device.DeviceID,
				Platform: device.Platform,
				Success:  false,
				Error:    err.Error(),
			})
			continue
		}

		deliveryID := uuid.New().String()
		pushNotification := entity.PushNotification{
			NotificationID: uuid.New().String(),
			DeliveryID:     deliveryID,
			DeviceID:       device.DeviceID,
			PushToken:      device.PushToken,
			Platform:       device.Platform,
			Title:          req.Title,
			Body:           req.Body,
			Data:           req.Data,
			Sound:          req.Sound,
			IdempotencyKey: deliveryID,
		}

		ctx, cancel := contextWithTimeout(c.Request.Context(), 10*time.Second)
		res, pushErr := provider.Send(ctx, pushNotification)
		cancel()

		if pushErr != nil && res == nil {
			errMsg := pushErr.Error()
			res = &entity.SendResult{
				Success:      false,
				ErrorMessage: &errMsg,
			}
		}

		if res != nil && res.Success {
			successCount++
			results = append(results, deviceResult{
				DeviceID: device.DeviceID,
				Platform: device.Platform,
				Success:  true,
				Result:   res,
			})
		} else {
			failureCount++
			errMsg := "unknown error"
			if res != nil && res.ErrorMessage != nil {
				errMsg = *res.ErrorMessage
			} else if pushErr != nil {
				errMsg = pushErr.Error()
			}
			results = append(results, deviceResult{
				DeviceID: device.DeviceID,
				Platform: device.Platform,
				Success:  false,
				Result:   res,
				Error:    errMsg,
			})
		}
	}

	response.OK(c, "PUSH_BATCH_COMPLETED", gin.H{
		"user_id":       req.UserID,
		"total_devices": len(devices),
		"success_count": successCount,
		"failure_count": failureCount,
		"results":       results,
	})
}

// RegisterTestDevice allows registering a user device directly for testing without Kong JWT headers.
func (h *NotificationHandler) RegisterTestDevice(c *gin.Context) {
	if h.deviceRepo == nil {
		response.Error(c, http.StatusServiceUnavailable, "SERVICE_UNAVAILABLE", "device repository is not configured")
		return
	}

	var req request.RegisterTestDeviceRequest
	if err := c.ShouldBindJSON(&req); err != nil {
		response.BadRequest(c, "INVALID_REQUEST_BODY", err.Error())
		return
	}

	device := &entity.UserDevice{
		UserID:     req.UserID,
		DeviceID:   req.DeviceID,
		Platform:   entity.ParsePlatform(req.Platform),
		PushToken:  req.PushToken,
		AppVersion: req.AppVersion,
		DeviceName: req.DeviceName,
		IsActive:   true,
	}

	if err := h.deviceRepo.Register(c.Request.Context(), device); err != nil {
		response.InternalServerError(c, "REGISTER_DEVICE_FAILED", err.Error())
		return
	}

	response.Created(c, "DEVICE_REGISTERED", gin.H{
		"user_id":   device.UserID,
		"device_id": device.DeviceID,
		"platform":  device.Platform,
		"is_active": device.IsActive,
	})
}

func contextWithTimeout(ctx context.Context, d time.Duration) (context.Context, context.CancelFunc) {
	return context.WithTimeout(ctx, d)
}
