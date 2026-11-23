package com.resqnow.auth.mapper;

import com.resqnow.auth.dto.response.auth.AuthResponse;
import com.resqnow.auth.dto.response.auth.TokenResponse;
import com.resqnow.auth.dto.response.user.UserPrivateDto;
import com.resqnow.auth.entity.User;

import java.time.Instant;

public class AuthMapper {

    private AuthMapper() {
    }

    public static AuthResponse toAuthResponse(
        User user,
        String accessToken,
        String refreshToken,
        Instant accessTokenExpiresAt,
        Instant refreshTokenExpiresAt
    ) {

        TokenResponse tokens = new TokenResponse(
            accessToken,
            refreshToken,
            "Bearer",
            accessTokenExpiresAt,
            refreshTokenExpiresAt
        );

        UserPrivateDto userDto = UserMapper.toPrivateDto(user);

        return new AuthResponse(tokens, userDto);
    }
}