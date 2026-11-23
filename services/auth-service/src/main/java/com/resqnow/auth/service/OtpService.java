
package com.resqnow.auth.service;

import com.resqnow.auth.enums.OtpPurpose;

import lombok.RequiredArgsConstructor;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.Map;
import java.security.SecureRandom;
import java.util.List;

@Service
@RequiredArgsConstructor
public class OtpService {

    private static final Duration OTP_TTL = Duration.ofMinutes(5);
    private static final int MAX_ATTEMPTS = 5;

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private static final String KEY_PREFIX = "auth:otp:";

    private static final DefaultRedisScript<Long> CONSUME_SCRIPT =
        new DefaultRedisScript<>("""
            if redis.call('HGET', KEYS[1], 'codeHash') == ARGV[1] then
                return redis.call('DEL', KEYS[1])
            end
            return 0
            """, Long.class);

    private final StringRedisTemplate redisTemplate;
    private final PasswordEncoder passwordEncoder;
    private final EmailService emailService;

    public void generateAndSendOtp(String email, OtpPurpose purpose) {

        String normalizedEmail = normalizeEmail(email);
        String key = buildKey(normalizedEmail, purpose);

        String code = generateCode();
        String codeHash = passwordEncoder.encode(code);

        redisTemplate.opsForHash().putAll(
            key,
            Map.of(
                "codeHash", codeHash,
                "attempts", "0"
            )
        );

        redisTemplate.expire(key, OTP_TTL);

        try {
            emailService.sendOtp(normalizedEmail, code);
        } catch (RuntimeException exception) {
            redisTemplate.delete(key);
            throw exception;
        }
    }

    public void verifyOtp(
        String email,
        String code,
        OtpPurpose purpose
    ) {

        String normalizedEmail = normalizeEmail(email);
        String key = buildKey(normalizedEmail, purpose);

        String codeHash = (String) redisTemplate
            .opsForHash()
            .get(key, "codeHash");

        if (codeHash == null) {
            throw new IllegalStateException(
                "OTP not found or expired"
            );
        }

        String attemptsValue = (String) redisTemplate
            .opsForHash()
            .get(key, "attempts");

        int attempts = attemptsValue == null
            ? 0
            : Integer.parseInt(attemptsValue);

        if (attempts >= MAX_ATTEMPTS) {
            redisTemplate.delete(key);
            throw new IllegalStateException(
                "Maximum OTP attempts exceeded"
            );
        }

        if (!passwordEncoder.matches(code, codeHash)) {

            Long updatedAttempts = redisTemplate
                .opsForHash()
                .increment(key, "attempts", 1);

            if (updatedAttempts != null &&
                updatedAttempts >= MAX_ATTEMPTS) {
                redisTemplate.delete(key);
            }

            throw new com.resqnow.auth.exception.InvalidTokenException("Invalid OTP code");
        }

        Long consumed = redisTemplate.execute(
            CONSUME_SCRIPT,
            List.of(key),
            codeHash
        );

        if (consumed == null || consumed != 1L) {
            throw new com.resqnow.auth.exception.InvalidTokenException(
                "OTP has already been used or expired"
            );
        }
    }

    private String generateCode() {
        return String.format(
            "%06d",
            SECURE_RANDOM.nextInt(1_000_000)
        );
    }

    private String normalizeEmail(String email) {
        return email.trim().toLowerCase();
    }

    private String buildKey(String email, OtpPurpose purpose) {
        return KEY_PREFIX + purpose.name() + ":" + email;
    }
}
