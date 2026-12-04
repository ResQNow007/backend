package middleware

import (
	"crypto/rsa"
	"crypto/subtle"
	"errors"
	"fmt"
	"net/http"
	"os"
	"strings"

	"notification-service/internal/domain/auth"
	"notification-service/internal/domain/permissions"
	"notification-service/pkg/response"

	"github.com/gin-gonic/gin"
	"github.com/golang-jwt/jwt/v4"
	"github.com/google/uuid"
)

// LoadRSAPublicKey loads an RSA public key from a PEM file.
func LoadRSAPublicKey(path string) (*rsa.PublicKey, error) {
	cleaned := strings.TrimPrefix(path, "file:")
	pemBytes, err := os.ReadFile(cleaned)
	if err != nil {
		return nil, fmt.Errorf("failed to read JWT public key from %s: %w", cleaned, err)
	}
	pubKey, err := jwt.ParseRSAPublicKeyFromPEM(pemBytes)
	if err != nil {
		return nil, fmt.Errorf("failed to parse RSA public key from %s: %w", cleaned, err)
	}
	return pubKey, nil
}

// ExtractClientMiddleware validates ResQNow RS256 Bearer JWTs when present and injects auth.Client into the Gin context.
func ExtractClientMiddleware(publicKey *rsa.PublicKey, expectedIssuer string) gin.HandlerFunc {
	return func(c *gin.Context) {
		authHeader := c.GetHeader("Authorization")
		if authHeader == "" {
			c.Next()
			return
		}

		const bearerPrefix = "Bearer "
		if !strings.HasPrefix(authHeader, bearerPrefix) {
			response.Error(c, http.StatusUnauthorized, "UNAUTHORIZED", "invalid authorization header format")
			c.Abort()
			return
		}

		tokenStr := strings.TrimSpace(strings.TrimPrefix(authHeader, bearerPrefix))
		if tokenStr == "" || publicKey == nil {
			response.Error(c, http.StatusUnauthorized, "UNAUTHORIZED", "missing or unverifiable access token")
			c.Abort()
			return
		}

		claims := jwt.MapClaims{}
		token, err := jwt.ParseWithClaims(tokenStr, claims, func(t *jwt.Token) (interface{}, error) {
			if _, ok := t.Method.(*jwt.SigningMethodRSA); !ok {
				return nil, fmt.Errorf("unexpected signing method: %v", t.Header["alg"])
			}
			return publicKey, nil
		})
		if err != nil || !token.Valid {
			response.Error(c, http.StatusUnauthorized, "UNAUTHORIZED", "invalid or expired access token")
			c.Abort()
			return
		}

		if expectedIssuer != "" && !claims.VerifyIssuer(expectedIssuer, true) {
			response.Error(c, http.StatusUnauthorized, "UNAUTHORIZED", "invalid token issuer")
			c.Abort()
			return
		}

		tokenType, _ := claims["token_type"].(string)
		if tokenType != "access" {
			response.Error(c, http.StatusUnauthorized, "UNAUTHORIZED", "token is not an access token")
			c.Abort()
			return
		}

		sub, _ := claims["sub"].(string)
		userID, err := uuid.Parse(sub)
		if err != nil || userID == uuid.Nil {
			response.Error(c, http.StatusUnauthorized, "UNAUTHORIZED", "invalid subject claim in token")
			c.Abort()
			return
		}

		roles := extractStringSlice(claims["roles"])
		perms := make(map[permissions.PermissionCode]struct{})
		for _, p := range extractStringSlice(claims["permissions"]) {
			perms[permissions.PermissionCode(p)] = struct{}{}
		}

		client := &auth.Client{
			ID:          userID,
			Roles:       roles,
			Permissions: perms,
		}

		c.Set("client", client)
		c.Next()
	}
}

// RequireAuth ensures a valid authenticated client is present in the request context.
func RequireAuth() gin.HandlerFunc {
	return func(c *gin.Context) {
		client, err := auth.GetClient(c)
		if err != nil || client == nil || client.ID == uuid.Nil {
			response.Error(c, http.StatusUnauthorized, "UNAUTHORIZED", "authentication required")
			c.Abort()
			return
		}
		c.Next()
	}
}

// OptionalInternalAuth validates X-Internal-Api-Key when INTERNAL_API_KEY is configured,
// or permits ADMIN JWT callers.
func OptionalInternalAuth(internalAPIKey string) gin.HandlerFunc {
	return func(c *gin.Context) {
		if internalAPIKey == "" {
			c.Next()
			return
		}

		provided := c.GetHeader("X-Internal-Api-Key")
		if subtle.ConstantTimeCompare([]byte(provided), []byte(internalAPIKey)) == 1 {
			c.Next()
			return
		}

		if client, err := auth.GetClient(c); err == nil && client != nil && client.IsAdmin() {
			c.Next()
			return
		}

		response.Error(c, http.StatusUnauthorized, "UNAUTHORIZED", errors.New("invalid internal api key").Error())
		c.Abort()
	}
}

func extractStringSlice(raw interface{}) []string {
	items, ok := raw.([]interface{})
	if !ok {
		return nil
	}
	out := make([]string, 0, len(items))
	for _, item := range items {
		if s, ok := item.(string); ok && strings.TrimSpace(s) != "" {
			out = append(out, strings.TrimSpace(s))
		}
	}
	return out
}
