package com.resqnow.auth.dto.response.admin;

public record AdminStatsDto(
    long totalUsers,
    long regularUsers,
    long responders,
    long admins
) {}
