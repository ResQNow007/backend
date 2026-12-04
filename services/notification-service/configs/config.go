package configs

import (
	"fmt"
	"os"
	"strconv"
	"strings"
	"time"

	"github.com/joho/godotenv"
)

// Config holds the complete application configuration.
type Config struct {
	// Server
	Host            string
	Port            string
	Env             string
	ShutdownTimeout time.Duration
	EnableTestRoutes bool
	InternalAPIKey  string

	// JWT
	JWT JWTConfig

	// Database
	Database DatabaseConfig

	// Kafka
	Kafka KafkaConfig

	// Workers
	WorkerCount int
	QueueSize   int

	// Push notifications
	FCM  FCMConfig
	APNs APNsConfig

	// Retry
	Retry RetryConfig

	// Logging
	LogLevel string
}

type JWTConfig struct {
	PublicKeyPath string
	Issuer        string
}

type RetryConfig struct {
	MaxAttempts  int
	InitialDelay time.Duration
	MaxDelay     time.Duration
	JitterRatio  float64
}

type FCMConfig struct {
	CredentialsPath string
}

type APNsConfig struct{}

type KafkaConfig struct {
	Brokers        []string
	ServiceName    string
	Topics         KafkaTopics
	AutoCommit     bool
	MaxPollRecords int
	ConsumerGroup  string
}

type KafkaTopics struct {
	Events string
	Retry  string
	DLQ    string
}

type DatabaseConfig struct {
	Host     string
	Port     string
	User     string
	Password string
	Name     string
	SSLMode  string
}

// DSN returns the PostgreSQL connection string.
func (d DatabaseConfig) DSN() string {
	return fmt.Sprintf(
		"host=%s port=%s user=%s password=%s dbname=%s sslmode=%s",
		d.Host,
		d.Port,
		d.User,
		d.Password,
		d.Name,
		d.SSLMode,
	)
}

// LoadConfig loads configuration from environment variables.
func LoadConfig() (*Config, error) {
	_ = godotenv.Load()

	env := getEnv("SERVER_ENV", "development")

	cfg := &Config{
		Host:             getEnv("SERVER_HOST", "0.0.0.0"),
		Port:             getEnv("SERVER_PORT", "8084"),
		Env:              env,
		ShutdownTimeout:  getEnvDuration("SERVER_SHUTDOWN_TIMEOUT", 10*time.Second),
		EnableTestRoutes: getEnvBool("ENABLE_TEST_ROUTES", env != "production"),
		InternalAPIKey:   getEnv("INTERNAL_API_KEY", ""),

		JWT: JWTConfig{
			PublicKeyPath: getEnv("JWT_PUBLIC_KEY_PATH", "configs/keys/resqnow-rsa-public.pem"),
			Issuer:        getEnv("JWT_ISSUER", "resqnow-auth"),
		},

		Database: DatabaseConfig{
			Host:     getEnv("DB_HOST", "localhost"),
			Port:     getEnv("DB_PORT", "5432"),
			User:     getEnv("DB_USER", "postgres"),
			Password: getEnv("DB_PASSWORD", "postgres"),
			Name:     getEnv("DB_NAME", "resqnow_notification"),
			SSLMode:  getEnv("DB_SSL_MODE", "disable"),
		},

		Kafka: KafkaConfig{
			Brokers:     parseBrokers(getEnv("KAFKA_BROKERS", "localhost:9092")),
			ServiceName: getEnv("SERVICE_NAME", "notification-service"),
			Topics: KafkaTopics{
				Events: getEnv("KAFKA_TOPIC_EVENTS", "notifications.events"),
				Retry:  getEnv("KAFKA_TOPIC_RETRY", "notifications.retry"),
				DLQ:    getEnv("KAFKA_TOPIC_DLQ", "notifications.dlq"),
			},
			AutoCommit:     getEnvBool("KAFKA_AUTO_COMMIT", false),
			MaxPollRecords: getEnvInt("KAFKA_MAX_POLL_RECORDS", 100),
			ConsumerGroup:  getEnv("KAFKA_CONSUMER_GROUP", "notification-service-group"),
		},

		WorkerCount: getEnvInt("WORKER_COUNT", 4),
		QueueSize:   getEnvInt("QUEUE_SIZE", 1000),

		FCM: FCMConfig{
			CredentialsPath: getEnv("FCM_CREDENTIALS_PATH", "configs/firebase.json"),
		},

		APNs: APNsConfig{},

		Retry: RetryConfig{
			MaxAttempts:  getEnvInt("RETRY_MAX_ATTEMPTS", 3),
			InitialDelay: getEnvDuration("RETRY_INITIAL_DELAY", 1*time.Second),
			MaxDelay:     getEnvDuration("RETRY_MAX_DELAY", 30*time.Second),
			JitterRatio:  getEnvFloat("RETRY_JITTER_RATIO", 0.2),
		},

		LogLevel: getEnv("LOG_LEVEL", "info"),
	}

	return cfg, nil
}

func getEnv(key string, defaultVal string) string {
	value, exists := os.LookupEnv(key)
	if !exists || strings.TrimSpace(value) == "" {
		return defaultVal
	}
	return strings.TrimSpace(value)
}

func getEnvInt(key string, defaultVal int) int {
	value := getEnv(key, "")
	if value == "" {
		return defaultVal
	}
	intVal, err := strconv.Atoi(value)
	if err != nil {
		return defaultVal
	}
	return intVal
}

func getEnvFloat(key string, defaultVal float64) float64 {
	value := getEnv(key, "")
	if value == "" {
		return defaultVal
	}
	floatVal, err := strconv.ParseFloat(value, 64)
	if err != nil {
		return defaultVal
	}
	return floatVal
}

func getEnvBool(key string, defaultVal bool) bool {
	value := getEnv(key, "")
	if value == "" {
		return defaultVal
	}
	boolVal, err := strconv.ParseBool(value)
	if err != nil {
		return defaultVal
	}
	return boolVal
}

func getEnvDuration(key string, defaultVal time.Duration) time.Duration {
	value := getEnv(key, "")
	if value == "" {
		return defaultVal
	}
	duration, err := time.ParseDuration(value)
	if err != nil {
		return defaultVal
	}
	return duration
}

func parseBrokers(brokerString string) []string {
	parts := strings.Split(brokerString, ",")
	brokers := make([]string, 0, len(parts))
	for _, broker := range parts {
		broker = strings.TrimSpace(broker)
		if broker != "" {
			brokers = append(brokers, broker)
		}
	}
	return brokers
}
