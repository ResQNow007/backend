package com.resqnow.geolocation.security;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "security.jwt")
public record JwtProperties(String publicKeyPath, String issuer) {
}
