package com.resqnow.auth.dto.response.permission;

import java.util.UUID;

public record PermissionDto(
    UUID id,
    String name,
    String description
) {}