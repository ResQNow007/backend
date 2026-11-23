package com.resqnow.auth.dto.response.role;

import java.util.Set;
import java.util.UUID;

public record RoleDto(
    UUID id,
    String name,
    String description,
    Set<String> permissions
) {}