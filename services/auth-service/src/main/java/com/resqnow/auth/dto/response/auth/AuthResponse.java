package com.resqnow.auth.dto.response.auth;

import com.resqnow.auth.dto.response.user.UserPrivateDto;

public record AuthResponse(

    TokenResponse tokens,

    UserPrivateDto user

) {}