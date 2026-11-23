package com.resqnow.auth.dto.response.auth;

import java.time.Instant;

public record TokenResponse(

    String accessToken,

    String refreshToken,

    String tokenType,

    Instant accessTokenExpiresAt,

    Instant refreshTokenExpiresAt

) {}