package application

import (
	"context"
	"encoding/json"
	"fmt"
	"math"
	"math/rand"
	"time"

	"notification-service/configs"
)

type RetryMessage struct {
	DeliveryID        string         `json:"delivery_id"`
	NotificationID    string         `json:"notification_id"`
	EventID           string         `json:"event_id"`
	UserID            string         `json:"user_id"`
	DeviceID          string         `json:"device_id"`
	PushToken         string         `json:"push_token"`
	Platform          string         `json:"platform"`
	Title             string         `json:"title"`
	Body              string         `json:"body"`
	Data              map[string]any `json:"data,omitempty"`
	NotificationType  string         `json:"notification_type"`
	Attempts          int            `json:"attempts"`
	LastError         string         `json:"last_error"`
	NextExecutionTime time.Time      `json:"next_execution_time"`
}

type DLQMessage struct {
	OriginalEventID string    `json:"original_event_id"`
	EventType       string    `json:"event_type"`
	ErrorCode       string    `json:"error_code"`
	ErrorMessage    string    `json:"error_message"`
	Attempts        int       `json:"attempts"`
	FailedAt        time.Time `json:"failed_at"`
	DeliveryID      string    `json:"delivery_id,omitempty"`
	NotificationID  string    `json:"notification_id,omitempty"`
	UserID          string    `json:"user_id,omitempty"`
}

type KafkaPublisher interface {
	Publish(ctx context.Context, topic, key string, payload []byte) error
}

type RetryService struct {
	cfg       configs.RetryConfig
	topics    configs.KafkaTopics
	publisher KafkaPublisher
}

func NewRetryService(cfg configs.RetryConfig, topics configs.KafkaTopics, publisher KafkaPublisher) *RetryService {
	return &RetryService{
		cfg:       cfg,
		topics:    topics,
		publisher: publisher,
	}
}

// CalculateBackoff computes exponential backoff with jitter.
func (s *RetryService) CalculateBackoff(attempt int) time.Duration {
	if attempt <= 0 {
		attempt = 1
	}

	// Base delay: 2^(attempt-1) * initial_delay
	factor := math.Pow(2, float64(attempt-1))
	delay := time.Duration(factor * float64(s.cfg.InitialDelay))

	if delay > s.cfg.MaxDelay {
		delay = s.cfg.MaxDelay
	}

	// Add jitter +/- jitter_ratio
	if s.cfg.JitterRatio > 0 {
		jitterRange := float64(delay) * s.cfg.JitterRatio
		jitter := (rand.Float64()*2 - 1) * jitterRange
		delay = time.Duration(float64(delay) + jitter)
	}

	if delay < 0 {
		delay = s.cfg.InitialDelay
	}

	return delay
}

func (s *RetryService) ScheduleRetry(ctx context.Context, msg RetryMessage) error {

	payload, err := json.Marshal(msg)
	if err != nil {
		return fmt.Errorf("failed to marshal retry message: %w", err)
	}

	if s.publisher != nil {
		return s.publisher.Publish(ctx, s.topics.Retry, msg.NotificationID, payload)
	}

	return nil
}

func (s *RetryService) SendToDLQ(ctx context.Context, msg DLQMessage) error {

	payload, err := json.Marshal(msg)
	if err != nil {
		return fmt.Errorf("failed to marshal dlq message: %w", err)
	}

	if s.publisher != nil {
		return s.publisher.Publish(ctx, s.topics.DLQ, msg.OriginalEventID, payload)
	}

	return nil
}
