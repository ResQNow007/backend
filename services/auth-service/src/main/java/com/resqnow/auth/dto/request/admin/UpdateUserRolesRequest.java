package com.resqnow.auth.dto.request.admin;

import jakarta.validation.constraints.NotEmpty;

import java.util.Set;

public record UpdateUserRolesRequest(
    @NotEmpty(message = "Roles cannot be empty")
    Set<String> roles
) {}
