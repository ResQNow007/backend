package errors

import "errors"

var (
	ErrDuplicateNotification = errors.New("duplicate notification for event and user")
	ErrDuplicateDelivery     = errors.New("duplicate delivery for notification and device")
	ErrDeviceNotFound        = errors.New("device not found")
	ErrPreferenceNotFound    = errors.New("notification preferences not found")
	ErrPreferenceOptedOut    = errors.New("user has opted out of this notification category")
	ErrTemplateNotFound      = errors.New("notification template not found")
	ErrNoActiveDevices       = errors.New("user has no active devices")
	ErrInvalidToken          = errors.New("invalid or expired push token")
	ErrPermanentFailure      = errors.New("permanent push failure")
	ErrTemporaryFailure      = errors.New("temporary push failure")
	ErrUnsupportedPlatform   = errors.New("unsupported device platform")
	ErrInvalidEventPayload   = errors.New("invalid event payload")
	ErrQueueFull             = errors.New("internal delivery queue is full")
	ErrQueueClosed           = errors.New("internal delivery queue is closed")
)
