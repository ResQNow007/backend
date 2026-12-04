package handler

import (
	"errors"
	"notification-service/internal/delivery/http/dto/request"
	"notification-service/internal/domain/entity"
	derr "notification-service/internal/domain/errors"
	"notification-service/pkg/response"

	"github.com/gin-gonic/gin"
)

type DeviceHandler struct {
	deviceRepo entity.DeviceRepository
}

func NewDeviceHandler(deviceRepo entity.DeviceRepository) *DeviceHandler {
	return &DeviceHandler{
		deviceRepo: deviceRepo,
	}
}

// List returns all registered devices belonging to the authenticated user.
func (h *DeviceHandler) List(c *gin.Context) {
	userID, ok := mustClient(c)
	if !ok {
		return
	}

	devices, err := h.deviceRepo.FindByUserID(c.Request.Context(), userID.String())
	if err != nil {
		response.InternalServerError(c, "LIST_DEVICES_FAILED", "failed to list devices")
		return
	}

	response.OK(c, "DEVICES_LISTED", devices)
}

// Register registers or updates a user's device.
func (h *DeviceHandler) Register(c *gin.Context) {
	userID, ok := mustClient(c)
	if !ok {
		return
	}

	var req request.RegisterDevice
	if err := c.ShouldBindJSON(&req); err != nil {
		response.BadRequest(c, "INVALID_REQUEST_BODY", "invalid request body")
		return
	}

	device := &entity.UserDevice{
		UserID:     userID.String(),
		DeviceID:   req.DeviceID,
		Platform:   entity.ParsePlatform(req.Platform),
		PushToken:  req.PushToken,
		AppVersion: req.AppVersion,
		DeviceName: req.DeviceName,
		IsActive:   true,
	}

	if err := h.deviceRepo.Register(c.Request.Context(), device); err != nil {
		response.InternalServerError(c, "REGISTER_DEVICE_FAILED", "failed to register device")
		return
	}

	response.Created(c, "DEVICE_REGISTERED", gin.H{
		"device_id": device.DeviceID,
		"platform":  device.Platform,
		"is_active": device.IsActive,
	})
}

// Delete removes a device belonging to the authenticated user.
func (h *DeviceHandler) Delete(c *gin.Context) {
	userID, ok := mustClient(c)
	if !ok {
		return
	}

	deviceID := c.Param("device_id")
	if deviceID == "" {
		response.BadRequest(c, "INVALID_PATH_PARAM", "device_id is required in path")
		return
	}

	err := h.deviceRepo.Delete(c.Request.Context(), userID.String(), deviceID)
	if err != nil {
		if errors.Is(err, derr.ErrDeviceNotFound) {
			response.NotFound(c, "DEVICE_NOT_FOUND", "device not found")
			return
		}
		response.InternalServerError(c, "DELETE_DEVICE_FAILED", "failed to delete device")
		return
	}

	response.OK(c, "DEVICE_DELETED", nil)
}
