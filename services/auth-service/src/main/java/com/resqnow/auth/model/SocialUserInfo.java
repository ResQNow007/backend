package com.resqnow.auth.model;

public record SocialUserInfo(
    String providerUserId,
    String email,
    boolean emailVerified,
    String fullName
) {}