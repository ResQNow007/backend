package com.resqnow.auth.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

@Slf4j
@Service
public class LoggingEmailService implements EmailService {

    @Override
    public void sendOtp(String email, String code) {
        log.warn(
            "Email delivery is not configured; OTP for {} was not sent",
            email
        );
    }
}
