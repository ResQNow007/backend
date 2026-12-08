package kafka

import (
	"context"
	"log"
	"net"
	"strconv"
	"time"

	"notification-service/configs"

	"github.com/segmentio/kafka-go"
)

// EnsureTopics creates the required Kafka topics if they do not already exist.
func EnsureTopics(ctx context.Context, cfg configs.KafkaConfig) {
	if len(cfg.Brokers) == 0 {
		return
	}

	dialCtx, cancel := context.WithTimeout(ctx, 10*time.Second)
	defer cancel()

	conn, err := kafka.DialContext(dialCtx, "tcp", cfg.Brokers[0])
	if err != nil {
		log.Printf("[Kafka] Could not dial broker %s to ensure topics: %v", cfg.Brokers[0], err)
		return
	}
	defer conn.Close()

	controller, err := conn.Controller()
	if err != nil {
		log.Printf("[Kafka] Could not resolve controller: %v", err)
		return
	}

	controllerAddr := net.JoinHostPort(controller.Host, strconv.Itoa(controller.Port))
	controllerConn, err := kafka.DialContext(dialCtx, "tcp", controllerAddr)
	if err != nil {
		log.Printf("[Kafka] Could not dial controller %s: %v", controllerAddr, err)
		return
	}
	defer controllerConn.Close()

	topicConfigs := []kafka.TopicConfig{
		{Topic: cfg.Topics.Events, NumPartitions: 3, ReplicationFactor: 1},
		{Topic: cfg.Topics.Retry, NumPartitions: 1, ReplicationFactor: 1},
		{Topic: cfg.Topics.DLQ, NumPartitions: 1, ReplicationFactor: 1},
	}

	if err := controllerConn.CreateTopics(topicConfigs...); err != nil {
		log.Printf("[Kafka] Topic creation notice: %v", err)
		return
	}

	log.Printf("[Kafka] Ensured topics exist: %s, %s, %s", cfg.Topics.Events, cfg.Topics.Retry, cfg.Topics.DLQ)
}
