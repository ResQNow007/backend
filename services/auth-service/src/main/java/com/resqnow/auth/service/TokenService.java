
package com.resqnow.auth.service;

import com.resqnow.auth.model.TokenPair;
import com.resqnow.auth.security.JwtProperties;
import com.resqnow.auth.security.JwtService;
import com.resqnow.auth.util.TokenUtils;

import lombok.RequiredArgsConstructor;

import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class TokenService {

    private final JwtService jwtService;
    private final JwtProperties jwtProperties;

    public TokenPair generateTokens(
        UUID userId,
        Set<String> roles
    ) {

        Instant now = Instant.now();

        Instant accessTokenExpiresAt = now.plusMillis(
            jwtProperties.accessTokenExpiration()
        );

        Instant refreshTokenExpiresAt = now.plusMillis(
            jwtProperties.refreshTokenExpiration()
        );

        String accessToken = jwtService.generateAccessToken(
            userId,
            roles,
            now,
            accessTokenExpiresAt
        );

        String refreshToken = TokenUtils.generateRefreshToken();

        String refreshTokenHash = TokenUtils.hashToken(refreshToken);

        return new TokenPair(
            accessToken,
            refreshToken,
            refreshTokenHash,
            accessTokenExpiresAt,
            refreshTokenExpiresAt
        );
    }

    public String hashRefreshToken(String refreshToken) {
        return TokenUtils.sha256(refreshToken);
    }

}
