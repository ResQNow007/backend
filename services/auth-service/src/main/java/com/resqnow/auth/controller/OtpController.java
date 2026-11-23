
package com.resqnow.auth.controller;

import com.resqnow.auth.dto.request.auth.RequestOtpRequest;
import com.resqnow.auth.dto.request.auth.VerifyOtpRequest;
import com.resqnow.auth.service.OtpService;

import jakarta.validation.Valid;

import lombok.RequiredArgsConstructor;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/auth/otp")
@RequiredArgsConstructor
public class OtpController {

    private final OtpService otpService;

    @PostMapping("/request")
    public ResponseEntity<Void> requestOtp(
        @Valid @RequestBody RequestOtpRequest request
    ) {

        otpService.generateAndSendOtp(
            request.email(),
            request.purpose()
        );

        return ResponseEntity.accepted().build();
    }

    @PostMapping("/verify")
    public ResponseEntity<Void> verifyOtp(
        @Valid @RequestBody VerifyOtpRequest request
    ) {

        otpService.verifyOtp(
            request.email(),
            request.code(),
            request.purpose()
        );

        return ResponseEntity.noContent().build();
    }
}
