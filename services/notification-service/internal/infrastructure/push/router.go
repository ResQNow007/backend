package push

import (
	"fmt"
	"notification-service/internal/domain/entity"
	derr "notification-service/internal/domain/errors"

	"sync"
)

type ProviderRouter struct {
	mu        sync.RWMutex
	providers map[entity.Platform]entity.PushProvider
	fallback  entity.PushProvider
}

func NewProviderRouter() *ProviderRouter {
	return &ProviderRouter{
		providers: make(map[entity.Platform]entity.PushProvider),
	}
}

func (r *ProviderRouter) Register(platform entity.Platform, provider entity.PushProvider) {
	r.mu.Lock()
	defer r.mu.Unlock()
	r.providers[platform] = provider
}

func (r *ProviderRouter) SetFallback(provider entity.PushProvider) {
	r.mu.Lock()
	defer r.mu.Unlock()
	r.fallback = provider
}

func (r *ProviderRouter) Resolve(platform entity.Platform) (entity.PushProvider, error) {
	r.mu.RLock()
	defer r.mu.RUnlock()

	p, exists := r.providers[platform]
	if exists && p != nil {
		return p, nil
	}
	if r.fallback != nil {
		return r.fallback, nil
	}

	return nil, fmt.Errorf("%w: %s", derr.ErrUnsupportedPlatform, platform)
}
