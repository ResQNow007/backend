package application

import (
	"context"
	"fmt"
	"notification-service/internal/domain/entity"
)

type TargetResolver struct {
	deviceRepo entity.DeviceRepository
}

func NewTargetResolver(deviceRepo entity.DeviceRepository) *TargetResolver {
	return &TargetResolver{
		deviceRepo: deviceRepo,
	}
}

type ResolvedTarget struct {
	UserID  string
	Devices []*entity.UserDevice
}

// Resolve identifies the user IDs matching the target and fetches their active devices.
func (r *TargetResolver) Resolve(ctx context.Context, target entity.Target) ([]ResolvedTarget, error) {
	var userIDs []string

	switch target.Type {
	case entity.TargetTypeUser:
		userIDs = target.UserIDs
	case entity.TargetTypeResponder:
		if len(target.ResponderIDs) > 0 {
			userIDs = target.ResponderIDs
		} else {
			userIDs = target.UserIDs
		}
	case entity.TargetTypeDriver:
		if len(target.DriverIDs) > 0 {
			userIDs = target.DriverIDs
		} else {
			userIDs = target.UserIDs
		}
	case entity.TargetTypeStore:
		if len(target.StoreIDs) > 0 {
			userIDs = target.StoreIDs
		} else {
			userIDs = target.UserIDs
		}
	case entity.TargetTypeRole:
		userIDs = target.Roles
	case entity.TargetTypeCity:
		if target.City != "" {
			userIDs = target.UserIDs
		}
	case entity.TargetTypeAllUsers:
		allIDs, err := r.deviceRepo.FindAllActiveUserIDs(ctx)
		if err != nil {
			return nil, fmt.Errorf("failed to resolve all active users: %w", err)
		}
		userIDs = allIDs
	default:
		userIDs = target.UserIDs
	}

	if len(userIDs) == 0 {
		return nil, fmt.Errorf("no target user IDs found for target type %s", target.Type)
	}

	userIDs = dedupeStrings(userIDs)

	devicesMap, err := r.deviceRepo.FindActiveByUserIDs(ctx, userIDs)
	if err != nil {
		return nil, fmt.Errorf("failed to fetch devices for targets: %w", err)
	}

	results := make([]ResolvedTarget, 0, len(userIDs))
	for _, uid := range userIDs {
		results = append(results, ResolvedTarget{
			UserID:  uid,
			Devices: devicesMap[uid],
		})
	}

	return results, nil
}

func dedupeStrings(items []string) []string {
	seen := make(map[string]struct{}, len(items))
	out := make([]string, 0, len(items))
	for _, item := range items {
		if item == "" {
			continue
		}
		if _, ok := seen[item]; ok {
			continue
		}
		seen[item] = struct{}{}
		out = append(out, item)
	}
	return out
}
