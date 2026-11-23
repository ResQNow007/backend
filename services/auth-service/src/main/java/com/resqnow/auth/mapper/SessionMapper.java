package com.resqnow.auth.mapper;

import com.resqnow.auth.dto.response.session.SessionDto;
import com.resqnow.auth.entity.Session;

public class SessionMapper {

    private SessionMapper() {
    }

    public static SessionDto toDto(Session session) {

        return new SessionDto(
            session.getId(),
            session.getDeviceId(),
            session.getDeviceName(),
            session.getPlatform(),
            session.getLastUsedAt(),
            session.getCreatedAt(),
            session.getRefreshTokenExpiresAt()
        );
    }
}