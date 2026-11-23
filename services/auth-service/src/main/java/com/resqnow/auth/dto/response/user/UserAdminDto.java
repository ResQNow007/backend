package com.resqnow.auth.dto.response.user;

import com.resqnow.auth.enums.AccountStatus;
import com.resqnow.auth.enums.AuthProvider;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

public record UserAdminDto(

    UUID id,

    String fullName,

    String email,

    String phoneNumber,

    AccountStatus accountStatus,

    AuthProvider authProvider,

    Set<String> roles,

    Instant createdAt,

    Instant updatedAt

) {}