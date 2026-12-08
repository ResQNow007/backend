package com.resqnow.auth.security;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "security.jwt")
public record JwtProperties(
    String privateKeyPath,
    String publicKeyPath,
    long accessTokenExpiration,
    long refreshTokenExpiration,
    String issuer
) {}
