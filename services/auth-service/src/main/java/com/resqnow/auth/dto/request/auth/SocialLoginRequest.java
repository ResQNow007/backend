package com.resqnow.auth.dto.request.auth;

import com.resqnow.auth.enums.AuthProvider;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record SocialLoginRequest(

    @NotBlank
    String token,

    @NotNull
    AuthProvider provider,

    @NotBlank
    String deviceId,

    String deviceName,

    @NotBlank
    String platform

) {}