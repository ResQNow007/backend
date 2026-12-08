package handler

import (
	"notification-service/internal/domain/auth"
	derr "notification-service/internal/domain/errors"
	"notification-service/pkg/response"

	"github.com/gin-gonic/gin"
	"github.com/google/uuid"
)

func clientID(c *gin.Context) uuid.UUID {
	client, err := auth.GetClient(c)
	if err != nil {
		return uuid.Nil
	}
	return client.ID
}

func mustClient(c *gin.Context) (uuid.UUID, bool) {
	id := clientID(c)
	if id == uuid.Nil {
		response.Error(c, 401, "UNAUTHORIZED", derr.ErrUnauthorized.Error())
		return uuid.Nil, false
	}
	return id, true
}

func idsFromStrings(values []string) ([]uuid.UUID, bool) {
	ids := make([]uuid.UUID, 0, len(values))
	for _, value := range values {
		id, err := uuid.Parse(value)
		if err != nil {
			return nil, false
		}
		ids = append(ids, id)
	}
	return ids, true
}

// stringToUUID converts a string to a UUID.
func stringToUUID(value string) (uuid.UUID, bool) {
	id, err := uuid.Parse(value)
	if err != nil {
		return uuid.Nil, false
	}

	return id, true
}
