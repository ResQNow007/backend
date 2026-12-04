package auth

import (
	"notification-service/internal/domain/permissions"
	"strings"

	"github.com/google/uuid"
)

// Client represents an authenticated user extracted from a ResQNow JWT.
type Client struct {
	ID          uuid.UUID
	Roles       []string
	Permissions map[permissions.PermissionCode]struct{}
}

// HasRole checks if the client has the given role (case-insensitive, with or without ROLE_ prefix).
func (c *Client) HasRole(role string) bool {
	target := strings.TrimPrefix(strings.ToUpper(strings.TrimSpace(role)), "ROLE_")
	for _, r := range c.Roles {
		normalized := strings.TrimPrefix(strings.ToUpper(strings.TrimSpace(r)), "ROLE_")
		if normalized == target {
			return true
		}
	}
	return false
}

// IsSuperAdmin checks if the client is super admin.
func (c *Client) IsSuperAdmin() bool {
	return c.HasRole("SUPER_ADMIN")
}

// IsAdmin checks if the client is admin or super admin.
func (c *Client) IsAdmin() bool {
	return c.HasRole("ADMIN") || c.IsSuperAdmin()
}

// IsResponder checks if the client has the RESPONDER role.
func (c *Client) IsResponder() bool {
	return c.HasRole("RESPONDER")
}

// IsOwner checks if the client owns the target resource.
func (c *Client) IsOwner(ownerID uuid.UUID) bool {
	return c.ID == ownerID
}

// HasPermission checks if the client has a specific permission code.
func (c *Client) HasPermission(permission permissions.PermissionCode) bool {
	_, ok := c.Permissions[permission]
	return ok
}

// Can checks access permission with SUPER_ADMIN bypass.
func (c *Client) Can(permission permissions.PermissionCode) bool {
	if c.IsSuperAdmin() {
		return true
	}
	return c.HasPermission(permission)
}
