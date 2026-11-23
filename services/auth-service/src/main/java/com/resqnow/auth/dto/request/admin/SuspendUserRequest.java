package com.resqnow.auth.dto.request.admin;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.Instant;

public record SuspendUserRequest(

    Instant suspendedUntil,

    @NotBlank
    @Size(max = 255)
    String reason

) {}
