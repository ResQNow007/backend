package com.resqnow.incident.model;

import org.springframework.security.core.Authentication;

import java.util.UUID;

public record CurrentUser(UUID id, boolean administrator) {

    public static CurrentUser from(Authentication authentication) {
        if (!(authentication.getPrincipal() instanceof UUID userId)) {
            throw new IllegalStateException("Authenticated principal must be a UUID");
        }

        boolean administrator = authentication.getAuthorities().stream()
            .anyMatch(authority -> "ROLE_ADMIN".equals(authority.getAuthority()));

        return new CurrentUser(userId, administrator);
    }
}
