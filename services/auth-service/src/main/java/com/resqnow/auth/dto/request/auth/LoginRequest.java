package com.resqnow.auth.dto.request.auth;
import jakarta.validation.constraints.*;

public record LoginRequest(

    @NotBlank
    @Email
    String email,

    @NotBlank
    String password,

    @NotBlank
    String deviceId,

    String deviceName,

    @NotBlank
    String platform

) {}