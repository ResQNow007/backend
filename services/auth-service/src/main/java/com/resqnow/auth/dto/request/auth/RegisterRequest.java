package com.resqnow.auth.dto.request.auth;

import jakarta.validation.constraints.*;

public record RegisterRequest(
    @NotBlank(message="Full Name is required.")
    @Size(max=150)
    String fullName,

    @NotBlank(message="email is required.")
    @Email(message="l'addresse email est invalid")
    String email,

    @NotBlank(message="phone number is required.")
    @Size(max=30)
    String phoneNumber,

    @NotBlank(message="password is required")
    @Size(min=8,max=100)
    String password
) {}
