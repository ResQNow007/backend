package request

type RegisterDevice struct {
	DeviceID   string `json:"device_id" binding:"required"`
	Platform   string `json:"platform" binding:"required"`
	PushToken  string `json:"push_token" binding:"required"`
	AppVersion string `json:"app_version"`
	DeviceName string `json:"device_name"`
}
