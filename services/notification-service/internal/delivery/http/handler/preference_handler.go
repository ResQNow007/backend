package handler

import (
	"notification-service/internal/delivery/http/dto/request"
	"notification-service/internal/domain/entity"
	"notification-service/pkg/response"

	"github.com/gin-gonic/gin"
)

type PreferenceHandler struct {
	prefRepo entity.PreferenceRepository
}

func NewPreferenceHandler(prefRepo entity.PreferenceRepository) *PreferenceHandler {
	return &PreferenceHandler{
		prefRepo: prefRepo,
	}
}

// Get returns the authenticated user's notification preferences.
func (h *PreferenceHandler) Get(c *gin.Context) {
	userID, ok := mustClient(c)
	if !ok {
		return
	}

	pref, err := h.prefRepo.GetByUserID(c.Request.Context(), userID.String())
	if err != nil {
		response.InternalServerError(c, "GET_PREFERENCES_FAILED", "failed to get preferences")
		return
	}

	response.OK(c, "GET_PREFERENCES_SUCCESS", pref)
}

// Update updates the authenticated user's notification preferences.
func (h *PreferenceHandler) Update(c *gin.Context) {
	userID, ok := mustClient(c)
	if !ok {
		return
	}

	var req request.UpdatePreferences
	if err := c.ShouldBindJSON(&req); err != nil {
		response.BadRequest(c, "INVALID_REQUEST_BODY", "invalid request body")
		return
	}

	pref := &entity.NotificationPreferences{
		UserID:           userID.String(),
		IncidentUpdates:  req.IncidentUpdates,
		DispatchAlerts:   req.DispatchAlerts,
		ResponderUpdates: req.ResponderUpdates,
		SystemAlerts:     req.SystemAlerts,
	}

	if err := h.prefRepo.Upsert(c.Request.Context(), pref); err != nil {
		response.InternalServerError(c, "UPDATE_PREFERENCES_FAILED", "failed to update preferences")
		return
	}

	response.OK(c, "UPDATE_PREFERENCES_SUCCESS", pref)
}
