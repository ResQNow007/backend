package com.resqnow.auth.dto.response.session;

import java.time.Instant;
import java.util.UUID;

public record SessionDto(

    UUID id,

    String deviceId,

    String deviceName,

    String platform,

    Instant lastUsedAt,

    Instant createdAt,

    Instant refreshTokenExpiresAt

) {}