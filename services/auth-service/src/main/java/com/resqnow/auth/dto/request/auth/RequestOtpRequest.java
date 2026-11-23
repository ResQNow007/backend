package com.resqnow.auth.dto.request.auth;

import com.resqnow.auth.enums.OtpPurpose;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.*;

public record RequestOtpRequest(

    @NotBlank
    @Email
    String email,

    @NotNull
    OtpPurpose purpose

) {}