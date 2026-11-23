
package com.resqnow.auth.controller;

import com.resqnow.auth.dto.response.session.SessionDto;
import com.resqnow.auth.service.SessionService;

import lombok.RequiredArgsConstructor;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/sessions")
@RequiredArgsConstructor
public class SessionController {

    private final SessionService sessionService;

    @GetMapping
    public ResponseEntity<List<SessionDto>> getUserSessions(
        @AuthenticationPrincipal UUID userId
    ) {

        return ResponseEntity.ok(
            sessionService.getUserSessions(userId)
        );
    }

    @GetMapping("/active")
    public ResponseEntity<List<SessionDto>> getActiveSessions(
        @AuthenticationPrincipal UUID userId
    ) {

        return ResponseEntity.ok(
            sessionService.getActiveSessions(userId)
        );
    }

    @DeleteMapping("/{sessionId}")
    public ResponseEntity<Void> revokeSession(
        @AuthenticationPrincipal UUID userId,
        @PathVariable UUID sessionId
    ) {

        sessionService.revokeSession(
            sessionId,
            userId,
            "USER_REVOKED_SESSION"
        );

        return ResponseEntity.noContent().build();
    }
}
