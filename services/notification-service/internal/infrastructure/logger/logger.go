package logger

import (
	"sync"

	"go.uber.org/zap"
	"go.uber.org/zap/zapcore"
)

var (
	log  *zap.Logger
	mu   sync.RWMutex
	once sync.Once
)

func Init(level string) error {
	mu.Lock()
	defer mu.Unlock()
	var cfg zap.Config
	if level == "debug" {
		cfg = zap.NewDevelopmentConfig()
		cfg.EncoderConfig.EncodeLevel = zapcore.CapitalColorLevelEncoder
	} else {
		cfg = zap.NewProductionConfig()
	}
	l, err := cfg.Build()
	if err != nil {
		return err
	}
	log = l
	return nil
}

func GetLogger() *zap.Logger {
	mu.RLock()
	if log != nil {
		mu.RUnlock()
		return log
	}
	mu.RUnlock()
	once.Do(func() {
		mu.Lock()
		defer mu.Unlock()
		log, _ = zap.NewProduction()
	})
	return log
}

// Raccourcis pour le logging
func Debug(msg string, fields ...zap.Field) { GetLogger().Debug(msg, fields...) }
func Info(msg string, fields ...zap.Field)  { GetLogger().Info(msg, fields...) }
func Warn(msg string, fields ...zap.Field)  { GetLogger().Warn(msg, fields...) }
func Error(msg string, fields ...zap.Field) { GetLogger().Error(msg, fields...) }
func Panic(msg string, fields ...zap.Field) { GetLogger().Panic(msg, fields...) }
func Fatal(msg string, fields ...zap.Field) { GetLogger().Fatal(msg, fields...) }

func Close() error {
	mu.RLock()
	defer mu.RUnlock()
	if log != nil {
		_ = log.Sync()
	}
	return nil
}
