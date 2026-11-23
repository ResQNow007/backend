package com.resqnow.auth.security;

import io.jsonwebtoken.*;
import io.jsonwebtoken.security.Keys;
import io.jsonwebtoken.io.Decoders;

import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;

import java.time.Instant;
import java.util.Date;
import java.util.Set;
import java.util.UUID;

@Service
public class JwtService {

    private final JwtProperties properties;
    private final SecretKey signingKey;

    public JwtService(JwtProperties properties) {
        this.properties = properties;

        this.signingKey = Keys.hmacShaKeyFor(
            Decoders.BASE64.decode(properties.secret())
        );
    }

    public String generateAccessToken(
    UUID userId,
    Set<String> roles,
    Instant issuedAt,
    Instant expiresAt
    ) {

        return Jwts.builder()
            .subject(userId.toString())
            .issuer(properties.issuer())
            .issuedAt(Date.from(issuedAt))
            .expiration(Date.from(expiresAt))
            .id(UUID.randomUUID().toString())
            .claim("token_type", "access")
            .claim("roles", roles)
            .signWith(signingKey)
            .compact();
    }


    public Jws<Claims> validateToken(String token) {

        return Jwts.parser()
            .verifyWith(signingKey)
            .requireIssuer(properties.issuer())
            .build()
            .parseSignedClaims(token);
    }

    public UUID extractUserId(String token) {

        Claims claims = validateToken(token).getPayload();

        return UUID.fromString(claims.getSubject());
    }

    public Instant extractExpiration(String token) {

        Claims claims = validateToken(token).getPayload();

        return claims.getExpiration().toInstant();
    }

    public boolean isTokenValid(String token) {

        try {
            Claims claims = validateToken(token).getPayload();

            return "access".equals(
                claims.get("token_type", String.class)
            );

        } catch (JwtException | IllegalArgumentException e) {
            return false;
        }
    }
}
