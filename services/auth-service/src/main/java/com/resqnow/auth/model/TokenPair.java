package com.resqnow.auth.model;

import java.time.Instant;

public record TokenPair(

    String accessToken,

    String refreshToken,

    String refreshTokenHash,

    Instant accessTokenExpiresAt,

    Instant refreshTokenExpiresAt

) {}