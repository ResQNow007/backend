package auth

import (
	"errors"

	"github.com/gin-gonic/gin"
)

// GetClient extrait le client du contexte Gin
func GetClient(c *gin.Context) (*Client, error) {
	value, exists := c.Get("client")

	if !exists {
		return nil, errors.New("client not found in context")
	}

	client, ok := value.(*Client)

	if !ok {
		return nil, errors.New("invalid client type in context")
	}

	return client, nil
}
