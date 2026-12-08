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

	"github.com/segmentio/kafka-go"
)

type Consumer struct {
	reader    *kafka.Reader
	processor *application.EventProcessor
	topic     string
}

func NewConsumer(cfg configs.KafkaConfig, processor *application.EventProcessor) *Consumer {
	reader := kafka.NewReader(kafka.ReaderConfig{
		Brokers:        cfg.Brokers,
		GroupID:        cfg.ConsumerGroup,
		Topic:          cfg.Topics.Events,
		MinBytes:       10e3, // 10KB
		MaxBytes:       10e6, // 10MB
		CommitInterval: 0,    // Manual commit after durable queue scheduling
		MaxWait:        500 * time.Millisecond,
		StartOffset:    kafka.FirstOffset,
	})

	return &Consumer{
		reader:    reader,
		processor: processor,
		topic:     cfg.Topics.Events,
	}
}

func (c *Consumer) Start(ctx context.Context) error {
	log.Printf("[Kafka Consumer] Starting consumer on topic '%s'...", c.topic)

	for {
		select {
		case <-ctx.Done():
			log.Println("[Kafka Consumer] Context cancelled, shutting down consumer loop.")
			return nil
		default:
		}

		msg, err := c.reader.FetchMessage(ctx)
		if err != nil {
			if errors.Is(err, context.Canceled) || errors.Is(err, io.EOF) {
				return nil
			}
			log.Printf("[Kafka Consumer] Error fetching message: %v", err)
			time.Sleep(500 * time.Millisecond)
			continue
		}

		var event entity.EventEnvelope
		if err := json.Unmarshal(msg.Value, &event); err != nil {
			log.Printf("[Kafka Consumer] Malformed JSON payload (offset %d): %v", msg.Offset, err)
			// Commit malformed message to avoid infinite crash loop
			_ = c.reader.CommitMessages(ctx, msg)
			continue
		}

		// Ack function commits the exact Kafka offset once the job is persisted and scheduled
		ackFunc := func(commitCtx context.Context) error {
			if err := c.reader.CommitMessages(commitCtx, msg); err != nil {
				log.Printf("[Kafka Consumer] Failed to commit offset %d: %v", msg.Offset, err)
				return err
			}
			return nil
		}

		if err := c.processor.ProcessEvent(ctx, event, ackFunc); err != nil {
			log.Printf("[Kafka Consumer] Error processing event %s: %v", event.EventID, err)
		}
	}
}

func (c *Consumer) Close() error {
	if c.reader != nil {
		return c.reader.Close()
	}
	return nil
}
