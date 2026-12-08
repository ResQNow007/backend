package kafka

import (
	"context"
	"encoding/json"
	"errors"
	"io"
	"log"
	"time"

	"notification-service/configs"
	"notification-service/internal/application"
	"notification-service/internal/domain/entity"
	"notification-service/internal/queue"

	"github.com/segmentio/kafka-go"
)

type RetryConsumer struct {
	reader *kafka.Reader
	queue  queue.JobQueue
	topic  string
}

func NewRetryConsumer(cfg configs.KafkaConfig, q queue.JobQueue) *RetryConsumer {
	reader := kafka.NewReader(kafka.ReaderConfig{
		Brokers:        cfg.Brokers,
		GroupID:        cfg.ConsumerGroup + "-retry",
		Topic:          cfg.Topics.Retry,
		MinBytes:       10e3,
		MaxBytes:       10e6,
		CommitInterval: 0,
		MaxWait:        500 * time.Millisecond,
		StartOffset:    kafka.FirstOffset,
	})

	return &RetryConsumer{
		reader: reader,
		queue:  q,
		topic:  cfg.Topics.Retry,
	}
}

func (c *RetryConsumer) Start(ctx context.Context) error {
	log.Printf("[Kafka Retry Consumer] Starting retry consumer on topic '%s'...", c.topic)

	for {
		select {
		case <-ctx.Done():
			return nil
		default:
		}

		msg, err := c.reader.FetchMessage(ctx)
		if err != nil {
			if errors.Is(err, context.Canceled) || errors.Is(err, io.EOF) {
				return nil
			}
			time.Sleep(500 * time.Millisecond)
			continue
		}

		var retryMsg application.RetryMessage
		if err := json.Unmarshal(msg.Value, &retryMsg); err != nil {
			log.Printf("[Kafka Retry Consumer] Malformed retry JSON: %v", err)
			_ = c.reader.CommitMessages(ctx, msg)
			continue
		}

		// Wait until next execution time if needed
		now := time.Now().UTC()
		if retryMsg.NextExecutionTime.After(now) {
			waitDuration := retryMsg.NextExecutionTime.Sub(now)
			select {
			case <-ctx.Done():
				return nil
			case <-time.After(waitDuration):
			}
		}

		job := queue.DeliveryJob{
			DeliveryID:     retryMsg.DeliveryID,
			NotificationID: retryMsg.NotificationID,
			EventID:        retryMsg.EventID,
			UserID:         retryMsg.UserID,
			Device: &entity.UserDevice{
				DeviceID:  retryMsg.DeviceID,
				UserID:    retryMsg.UserID,
				Platform:  entity.Platform(retryMsg.Platform),
				PushToken: retryMsg.PushToken,
				IsActive:  true,
			},
			Title:            retryMsg.Title,
			Body:             retryMsg.Body,
			Data:             retryMsg.Data,
			NotificationType: retryMsg.NotificationType,
			Attempts:         retryMsg.Attempts,
			EnqueuedAt:       time.Now().UTC(),
			AckFunc: func(ackCtx context.Context) error {
				return c.reader.CommitMessages(ackCtx, msg)
			},
		}

		if err := c.queue.Enqueue(ctx, job); err != nil {
			log.Printf("[Kafka Retry Consumer] Failed to enqueue retry job: %v", err)
			time.Sleep(1 * time.Second)
			continue
		}
	}
}

func (c *RetryConsumer) Close() error {
	if c.reader != nil {
		return c.reader.Close()
	}
	return nil
}
