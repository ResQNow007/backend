package com.resqnow.auth.dto.request.auth;

import com.resqnow.auth.enums.OtpPurpose;
import jakarta.validation.constraints.*;

public record VerifyOtpRequest(

    @NotBlank
    @Email
    String email,

    @NotBlank
    @Size(min = 6, max = 6)
    String code,

    @NotNull
    OtpPurpose purpose

) {}