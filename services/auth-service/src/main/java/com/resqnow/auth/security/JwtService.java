package com.resqnow.auth.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jws;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import org.springframework.core.io.Resource;
import org.springframework.core.io.ResourceLoader;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.Set;
import java.util.UUID;

@Service
public class JwtService {

    private final JwtProperties properties;
    private final RSAPrivateKey privateKey;
    private final RSAPublicKey publicKey;

    public JwtService(JwtProperties properties, ResourceLoader resourceLoader) {
        this.properties = properties;
        this.privateKey = loadPrivateKey(resourceLoader, properties.privateKeyPath());
        this.publicKey = loadPublicKey(resourceLoader, properties.publicKeyPath());
    }

    public RSAPublicKey getPublicKey() {
        return publicKey;
    }

    public String generateAccessToken(
        UUID userId,
        Set<String> roles,
        Instant issuedAt,
        Instant expiresAt
    ) {
        return Jwts.builder()
            .header().keyId("resqnow-1").and()
            .subject(userId.toString())
            .issuer(properties.issuer())
            .issuedAt(Date.from(issuedAt))
            .expiration(Date.from(expiresAt))
            .id(UUID.randomUUID().toString())
            .claim("token_type", "access")
            .claim("roles", roles)
            .signWith(privateKey, Jwts.SIG.RS256)
            .compact();
    }

    public Jws<Claims> validateToken(String token) {
        return Jwts.parser()
            .verifyWith(publicKey)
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
            return "access".equals(claims.get("token_type", String.class));
        } catch (JwtException | IllegalArgumentException e) {
            return false;
        }
    }

    private static RSAPrivateKey loadPrivateKey(ResourceLoader resourceLoader, String location) {
        try {
            String pem = readPem(resourceLoader, location, "privateKeyPath");
            String base64 = pem
                .replace("-----BEGIN PRIVATE KEY-----", "")
                .replace("-----END PRIVATE KEY-----", "")
                .replaceAll("\\s", "");
            byte[] decoded = Base64.getDecoder().decode(base64);
            PKCS8EncodedKeySpec spec = new PKCS8EncodedKeySpec(decoded);
            return (RSAPrivateKey) KeyFactory.getInstance("RSA").generatePrivate(spec);
        } catch (IOException | GeneralSecurityException | IllegalArgumentException e) {
            throw new IllegalStateException("Failed to load RSA private key from: " + location, e);
        }
    }

    private static RSAPublicKey loadPublicKey(ResourceLoader resourceLoader, String location) {
        try {
            String pem = readPem(resourceLoader, location, "publicKeyPath");
            String base64 = pem
                .replace("-----BEGIN PUBLIC KEY-----", "")
                .replace("-----END PUBLIC KEY-----", "")
                .replaceAll("\\s", "");
            byte[] decoded = Base64.getDecoder().decode(base64);
            X509EncodedKeySpec spec = new X509EncodedKeySpec(decoded);
            return (RSAPublicKey) KeyFactory.getInstance("RSA").generatePublic(spec);
        } catch (IOException | GeneralSecurityException | IllegalArgumentException e) {
            throw new IllegalStateException("Failed to load RSA public key from: " + location, e);
        }
    }

    private static String readPem(ResourceLoader resourceLoader, String location, String propertyName) throws IOException {
        if (location == null || location.isBlank()) {
            throw new IllegalStateException("JWT " + propertyName + " must be configured");
        }
        if (location.startsWith("classpath:") || location.startsWith("file:")) {
            Resource resource = resourceLoader.getResource(location);
            try (InputStream is = resource.getInputStream()) {
                return new String(is.readAllBytes(), StandardCharsets.UTF_8);
            }
        }
        Path path = Path.of(location);
        if (Files.exists(path)) {
            return Files.readString(path, StandardCharsets.UTF_8);
        }
        Resource resource = resourceLoader.getResource(location);
        try (InputStream is = resource.getInputStream()) {
            return new String(is.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
