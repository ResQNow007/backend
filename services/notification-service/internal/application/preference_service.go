package application

import (
	"context"
	"notification-service/internal/domain/entity"
)

type PreferenceService struct {
	prefRepo entity.PreferenceRepository
}

func NewPreferenceService(prefRepo entity.PreferenceRepository) *PreferenceService {
	return &PreferenceService{prefRepo: prefRepo}
}

// CanNotify checks if the given user allows receiving notifications of the specified eventType.
func (s *PreferenceService) CanNotify(ctx context.Context, userID, eventType string) (bool, error) {
	pref, err := s.prefRepo.GetByUserID(ctx, userID)
	if err != nil {
		// If error or not found, default to true
		return true, nil
	}

	return pref.Allows(eventType), nil
}
