package com.resqnow.auth.dto.response.user;

import java.util.UUID;

public record UserPublicDto(

    UUID id,

    String fullName

) {}