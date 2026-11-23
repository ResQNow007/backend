package com.resqnow.auth.repository;

import java.util.*;

import org.springframework.data.jpa.repository.JpaRepository;
import com.resqnow.auth.entity.Session;

public interface SessionRepository extends JpaRepository<Session, UUID>{
    List<Session> findAllByUserId(UUID userId);
    Optional<Session> findByRefreshTokenHashAndRevokedAtIsNull(
        String refreshTokenHash
    );
    List<Session> findAllByUserIdAndRevokedAtIsNull(UUID userId);
    boolean existsByUserIdAndDeviceIdAndRevokedAtIsNull(
        UUID userId,
        String deviceId
    );
}
