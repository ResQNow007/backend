
package com.resqnow.auth.controller;

import com.resqnow.auth.dto.request.auth.*;
import com.resqnow.auth.dto.response.auth.AuthResponse;
import com.resqnow.auth.service.AuthService;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

import lombok.RequiredArgsConstructor;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;

    @PostMapping("/register")
    public ResponseEntity<AuthResponse> register(
        @Valid @RequestBody RegisterRequest request,
        HttpServletRequest httpRequest,
        @RequestHeader(value = "X-Device-Id", required = false) String deviceId,
        @RequestHeader(value = "X-Device-Name", required = false)
        String deviceName,
        @RequestHeader(value = "X-Platform", required = false) String platform
    ) {
        String finalDeviceId = (deviceId != null && !deviceId.isBlank())
            ? deviceId : UUID.randomUUID().toString();
        String finalPlatform = (platform != null && !platform.isBlank())
            ? platform : "MOBILE";
        String finalDeviceName = (deviceName != null && !deviceName.isBlank())
            ? deviceName : "Mobile App";

        AuthResponse response = authService.register(
            request,
            finalDeviceId,
            finalDeviceName,
            finalPlatform,
            getClientIp(httpRequest)
        );

        return ResponseEntity
            .status(HttpStatus.CREATED)
            .body(response);
    }

    @PostMapping("/login")
    public ResponseEntity<AuthResponse> login(
        @Valid @RequestBody LoginRequest request,
        HttpServletRequest httpRequest
    ) {

        AuthResponse response = authService.login(
            request,
            getClientIp(httpRequest)
        );

        return ResponseEntity.ok(response);
    }

    @PostMapping("/social")
    public ResponseEntity<AuthResponse> socialLogin(
        @Valid @RequestBody SocialLoginRequest request,
        HttpServletRequest httpRequest
    ) {

        AuthResponse response = authService.socialLogin(
            request,
            getClientIp(httpRequest)
        );

        return ResponseEntity.ok(response);
    }

    @PostMapping("/refresh")
    public ResponseEntity<AuthResponse> refreshTokens(
        @Valid @RequestBody RefreshTokenRequest request
    ) {

        return ResponseEntity.ok(
            authService.refreshTokens(request)
        );
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(
        @Valid @RequestBody LogoutRequest request
    ) {

        authService.logout(request);

        return ResponseEntity.noContent().build();
    }

    @PostMapping("/logout-all")
    public ResponseEntity<Void> logoutAll(
        @org.springframework.security.core.annotation.AuthenticationPrincipal
        UUID userId
    ) {

        authService.logoutAll(userId);

        return ResponseEntity.noContent().build();
    }

    private String getClientIp(HttpServletRequest request) {

        String forwardedFor = request.getHeader("X-Forwarded-For");

        if (forwardedFor != null && !forwardedFor.isBlank()) {
            return forwardedFor.split(",")[0].trim();
        }

        return request.getRemoteAddr();
    }
}
