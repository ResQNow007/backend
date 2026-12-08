package http

import (
	"crypto/rsa"
	"net/http"
	"notification-service/configs"
	"notification-service/internal/application"
	"notification-service/internal/delivery/http/handler"
	"notification-service/internal/delivery/http/middleware"
	"notification-service/internal/domain/entity"
	"notification-service/internal/infrastructure/push"

	"github.com/gin-gonic/gin"
)

func NewRouter(
	cfg *configs.Config,
	jwtPublicKey *rsa.PublicKey,
	deviceRepo entity.DeviceRepository,
	prefRepo entity.PreferenceRepository,
	notifRepo entity.NotificationRepository,
	eventProcessor *application.EventProcessor,
	providerRouter *push.ProviderRouter,
) *gin.Engine {
	if cfg != nil && cfg.Env == "production" {
		gin.SetMode(gin.ReleaseMode)
	}

	r := gin.New()
	r.Use(gin.Logger(), gin.Recovery())
	if cfg != nil {
		r.Use(middleware.ExtractClientMiddleware(jwtPublicKey, cfg.JWT.Issuer))
	} else {
		r.Use(middleware.ExtractClientMiddleware(jwtPublicKey, "resqnow-auth"))
	}

	healthHandler := func(c *gin.Context) {
		c.JSON(http.StatusOK, gin.H{
			"status":  "UP",
			"service": "notification-service",
		})
	}

	// Root & Actuator health probes (aligned with other ResQNow services)
	r.GET("/health", healthHandler)
	r.GET("/actuator/health", healthHandler)

	notifications := r.Group("/api/v1/notifications")
	notifications.GET("/health", healthHandler)

	deviceHandler := handler.NewDeviceHandler(deviceRepo)
	prefHandler := handler.NewPreferenceHandler(prefRepo)
	notificationHandler := handler.NewNotificationHandler(eventProcessor, providerRouter, deviceRepo, notifRepo)

	// Authenticated user endpoints (mobile/frontend via Kong)
	authed := notifications.Group("")
	authed.Use(middleware.RequireAuth())
	{
		authed.GET("/my", notificationHandler.ListMy)

		authed.GET("/devices", deviceHandler.List)
		authed.POST("/devices", deviceHandler.Register)
		authed.DELETE("/devices/:device_id", deviceHandler.Delete)

		authed.GET("/preferences", prefHandler.Get)
		authed.PUT("/preferences", prefHandler.Update)
	}

	// Internal / service-to-service endpoints
	internalAPIKey := ""
	if cfg != nil {
		internalAPIKey = cfg.InternalAPIKey
	}
	internal := notifications.Group("")
	internal.Use(middleware.OptionalInternalAuth(internalAPIKey))
	{
		internal.POST("/events", notificationHandler.SendEvent)
		internal.POST("/send-direct", notificationHandler.SendDirect)
	}

	// Optional standalone test endpoints for development
	if cfg == nil || cfg.EnableTestRoutes {
		testRoutes := notifications.Group("/test")
		testRoutes.POST("/events", notificationHandler.SendEvent)
		testRoutes.POST("/push", notificationHandler.SendDirect)
		testRoutes.POST("/devices", notificationHandler.RegisterTestDevice)
	}

	return r
}
