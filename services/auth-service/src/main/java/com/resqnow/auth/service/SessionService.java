package com.resqnow.auth.service;

import com.resqnow.auth.dto.response.session.SessionDto;
import com.resqnow.auth.entity.Session;
import com.resqnow.auth.exception.ResourceNotFoundException;
import com.resqnow.auth.exception.UnauthorizedOperationException;
import com.resqnow.auth.mapper.SessionMapper;
import com.resqnow.auth.repository.SessionRepository;

import jakarta.persistence.EntityNotFoundException;

import lombok.RequiredArgsConstructor;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class SessionService {

    private final SessionRepository sessionRepository;

    @Transactional
    public SessionDto createSession(
        UUID userId,
        String deviceId,
        String deviceName,
        String platform,
        String refreshTokenHash,
        Instant refreshTokenExpiresAt,
        String ipAddress
    ) {

        Instant now = Instant.now();

        Session session = Session.builder()
            .userId(userId)
            .deviceId(deviceId)
            .deviceName(deviceName)
            .platform(platform)
            .refreshTokenHash(refreshTokenHash)
            .refreshTokenExpiresAt(refreshTokenExpiresAt)
            .lastUsedAt(now)
            .ipAddress(ipAddress)
            .build();

        Session savedSession = sessionRepository.save(session);

        return SessionMapper.toDto(savedSession);
    }

    // Get all sessions belonging to a user
    public List<SessionDto> getUserSessions(UUID userId) {

        return sessionRepository.findAllByUserId(userId)
            .stream()
            .map(SessionMapper::toDto)
            .toList();
    }

    // Get active sessions belonging to a user
    public List<SessionDto> getActiveSessions(UUID userId) {

        return sessionRepository
            .findAllByUserIdAndRevokedAtIsNull(userId)
            .stream()
            .filter(session ->
                session.getRefreshTokenExpiresAt().isAfter(Instant.now())
            )
            .map(SessionMapper::toDto)
            .toList();
    }

    // Find an active session using its refresh token hash
    public Optional<Session> getActiveSessionByRefreshTokenHash(String hash) {
        return sessionRepository
            .findByRefreshTokenHashAndRevokedAtIsNull(hash);
    }

    // Update refresh token after rotation
    @Transactional
    public void rotateRefreshToken(
        UUID sessionId,
        String newRefreshTokenHash,
        Instant newRefreshTokenExpiresAt
    ) {

        Session session = sessionRepository.findById(sessionId)
            .orElseThrow(() ->
                new ResourceNotFoundException("Session not found")
            );

        if (session.getRevokedAt() != null ||
            !session.getRefreshTokenExpiresAt().isAfter(Instant.now())) {
            throw new IllegalStateException("Session is no longer active");
        }

        session.setRefreshTokenHash(newRefreshTokenHash);
        session.setRefreshTokenExpiresAt(newRefreshTokenExpiresAt);
        session.setLastUsedAt(Instant.now());

        sessionRepository.save(session);
    }

    // Revoke a specific session
    @Transactional
    public void revokeSession(
        UUID sessionId,
        UUID userId,
        String reason
    ) {

        Session session = sessionRepository.findById(sessionId)
            .orElseThrow(() ->
                new ResourceNotFoundException("Session not found")
            );

        if (!session.getUserId().equals(userId)) {
            throw new UnauthorizedOperationException("Unauthorized session access");
        }

        if (session.getRevokedAt() != null) {
            return;
        }

        session.setRevokedAt(Instant.now());
        session.setRevocationReason(reason);

        sessionRepository.save(session);
    }

    // Revoke all sessions belonging to a user
    @Transactional
    public void revokeAllSessions(UUID userId, String reason) {

        List<Session> sessions =
            sessionRepository.findAllByUserIdAndRevokedAtIsNull(userId);

        Instant now = Instant.now();

        sessions.forEach(session -> {
            session.setRevokedAt(now);
            session.setRevocationReason(reason);
        });

        sessionRepository.saveAll(sessions);
    }

    // Revoke a session using its refresh token hash
    @Transactional
    public void revokeByRefreshTokenHash(String hash, String reason) {

        Session session = sessionRepository
            .findByRefreshTokenHashAndRevokedAtIsNull(hash)
            .orElseThrow(() ->
                new ResourceNotFoundException("Active session not found")
            );

        session.setRevokedAt(Instant.now());
        session.setRevocationReason(reason);

        sessionRepository.save(session);
    }
}
