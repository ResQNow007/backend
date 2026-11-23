package com.resqnow.auth.dto.request.auth;

import jakarta.validation.constraints.NotBlank;

public record LogoutRequest(

    @NotBlank
    String refreshToken

) {}