package main

import (
	"context"
	"crypto/rsa"
	"fmt"
	"log"
	"net/http"
	"os"
	"os/signal"
	"syscall"
	"time"

	"notification-service/configs"
	"notification-service/internal/application"
	deliveryHttp "notification-service/internal/delivery/http"
	"notification-service/internal/delivery/http/middleware"
	"notification-service/internal/domain/entity"
	"notification-service/internal/infrastructure/kafka"
	"notification-service/internal/infrastructure/logger"
	"notification-service/internal/infrastructure/postgres"
	"notification-service/internal/infrastructure/push"
	"notification-service/internal/queue"
	"notification-service/internal/worker"

	"go.uber.org/zap"
)

func main() {
	cfg, err := configs.LoadConfig()
	if err != nil {
		log.Fatalf("Failed to load config: %v", err)
	}

	if err := logger.Init(cfg.LogLevel); err != nil {
		fmt.Printf("Error initializing logger: %v\n", err)
	}
	defer func() { _ = logger.Close() }()

	var jwtPublicKey *rsa.PublicKey
	if cfg.JWT.PublicKeyPath != "" {
		jwtPublicKey, err = middleware.LoadRSAPublicKey(cfg.JWT.PublicKeyPath)
		if err != nil {
			logger.Fatal("Failed to load JWT RSA public key", zap.Error(err))
		}
		log.Printf("Loaded JWT RSA public key from %s (issuer=%s)", cfg.JWT.PublicKeyPath, cfg.JWT.Issuer)
	}

	db, err := postgres.InitDB(cfg.Database.DSN())
	if err != nil {
		logger.Fatal("Failed to initialize database", zap.Error(err))
	}

	var (
		deviceRepo   entity.DeviceRepository
		prefRepo     entity.PreferenceRepository
		templateRepo entity.TemplateRepository
		notifRepo    entity.NotificationRepository
	)

	if db != nil {
		deviceRepo = postgres.NewDeviceRepository(db)
		prefRepo = postgres.NewPreferenceRepository(db)
		templateRepo = postgres.NewTemplateRepository(db)
		notifRepo = postgres.NewNotificationRepository(db)
	}

	providerRouter := push.NewProviderRouter()
	fcmProvider, err := push.NewFCMProvider(cfg.FCM)
	if err != nil {
		logger.Fatal("Failed to initialize FCM provider", zap.Error(err))
	}
	providerRouter.Register(entity.PlatformAndroid, fcmProvider)
	providerRouter.Register(entity.PlatformIOS, fcmProvider)
	providerRouter.Register(entity.PlatformWeb, fcmProvider)
	providerRouter.SetFallback(fcmProvider)

	deliveryQueue := queue.NewDeliveryQueue(cfg.QueueSize)
	kafkaProducer := kafka.NewProducer(cfg.Kafka)
	retryService := application.NewRetryService(cfg.Retry, cfg.Kafka.Topics, kafkaProducer)

	targetResolver := application.NewTargetResolver(deviceRepo)
	prefService := application.NewPreferenceService(prefRepo)
	templateService := application.NewTemplateService(templateRepo)
	deliveryService := application.NewDeliveryService(deliveryQueue)

	eventProcessor := application.NewEventProcessor(
		targetResolver,
		prefService,
		templateService,
		deliveryService,
		retryService,
		notifRepo,
	)

	workerPool := worker.NewPool(
		cfg.WorkerCount,
		deliveryQueue,
		deviceRepo,
		providerRouter,
		retryService,
		cfg.Retry,
	)

	workerCtx, cancelWorkers := context.WithCancel(context.Background())
	workerPool.Start(workerCtx)
	log.Printf("Worker pool started with %d workers.", cfg.WorkerCount)

	consumerCtx, cancelConsumers := context.WithCancel(context.Background())
	kafka.EnsureTopics(consumerCtx, cfg.Kafka)
	kafkaConsumer := kafka.NewConsumer(cfg.Kafka, eventProcessor)
	retryConsumer := kafka.NewRetryConsumer(cfg.Kafka, deliveryQueue)

	go func() {
		if err := kafkaConsumer.Start(consumerCtx); err != nil {
			log.Printf("[Kafka Consumer Error] %v", err)
		}
	}()

	go func() {
		if err := retryConsumer.Start(consumerCtx); err != nil {
			log.Printf("[Kafka Retry Consumer Error] %v", err)
		}
	}()

	routerHandler := deliveryHttp.NewRouter(
		cfg,
		jwtPublicKey,
		deviceRepo,
		prefRepo,
		notifRepo,
		eventProcessor,
		providerRouter,
	)
	httpServer := &http.Server{
		Addr:         fmt.Sprintf("%s:%s", cfg.Host, cfg.Port),
		Handler:      routerHandler,
		ReadTimeout:  10 * time.Second,
		WriteTimeout: 10 * time.Second,
	}

	go func() {
		log.Printf("HTTP Server listening on %s:%s...", cfg.Host, cfg.Port)
		if err := httpServer.ListenAndServe(); err != nil && err != http.ErrServerClosed {
			log.Fatalf("HTTP Server error: %v", err)
		}
	}()

	sigChan := make(chan os.Signal, 1)
	signal.Notify(sigChan, syscall.SIGINT, syscall.SIGTERM)
	sig := <-sigChan
	log.Printf("Received signal %v. Initiating graceful shutdown...", sig)

	shutdownCtx, shutdownCancel := context.WithTimeout(context.Background(), cfg.ShutdownTimeout)
	defer shutdownCancel()

	log.Println("Stopping HTTP Server...")
	_ = httpServer.Shutdown(shutdownCtx)

	log.Println("Stopping Kafka Consumers...")
	cancelConsumers()
	_ = kafkaConsumer.Close()
	_ = retryConsumer.Close()

	log.Println("Draining internal queue and waiting for workers...")
	deliveryQueue.Close()
	workerPool.Stop()
	cancelWorkers()

	log.Println("Closing Kafka Producer...")
	_ = kafkaProducer.Close()

	if db != nil {
		log.Println("Closing PostgreSQL connection pool...")
		sqlDB, err := db.DB()
		if err == nil {
			_ = sqlDB.Close()
		}
	}

	log.Println("Notification Service shut down successfully.")
}
