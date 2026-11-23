package com.resqnow.auth.service;

import com.resqnow.auth.dto.request.auth.LoginRequest;
import com.resqnow.auth.dto.request.auth.LogoutRequest;
import com.resqnow.auth.dto.request.auth.RefreshTokenRequest;
import com.resqnow.auth.dto.request.auth.RegisterRequest;
import com.resqnow.auth.dto.request.auth.SocialLoginRequest;

import com.resqnow.auth.dto.response.auth.AuthResponse;
import com.resqnow.auth.dto.response.auth.TokenResponse;

import com.resqnow.auth.entity.Role;
import com.resqnow.auth.entity.Session;
import com.resqnow.auth.entity.User;
import com.resqnow.auth.exception.AccountSuspendedException;
import com.resqnow.auth.exception.InvalidCredentialsException;
import com.resqnow.auth.exception.InvalidTokenException;
import com.resqnow.auth.exception.ResourceAlreadyExistsException;

import com.resqnow.auth.enums.AccountStatus;
import com.resqnow.auth.enums.AuthProvider;

import com.resqnow.auth.exception.SocialAccountConflictException;

import com.resqnow.auth.mapper.UserMapper;

import com.resqnow.auth.model.TokenPair;

import com.resqnow.auth.repository.RoleRepository;
import com.resqnow.auth.repository.UserRepository;

import lombok.RequiredArgsConstructor;

import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class AuthService {

    private static final String DEFAULT_ROLE = "USER";

    private static final String LOGOUT_REASON = "USER_LOGOUT";
    private static final String LOGOUT_ALL_REASON = "USER_LOGOUT_ALL";

    private final UserService userService;
    private final UserRepository userRepository;
    private final RoleRepository roleRepository;

    private final SessionService sessionService;
    private final TokenService tokenService;
    private final SocialAuthService socialAuthService;

    private final PasswordEncoder passwordEncoder;

    // Registration

    @Transactional
    public AuthResponse register(
        RegisterRequest request,
        String deviceId,
        String deviceName,
        String platform,
        String ipAddress
    ) {

        String email = normalizeEmail(request.email());

        if (userRepository.existsByEmail(email)) {
            throw new ResourceAlreadyExistsException(
                "An account already exists with this email"
            );
        }

        Role defaultRole = roleRepository.findByName(DEFAULT_ROLE)
            .orElseThrow(() -> new IllegalStateException(
                "Default role USER does not exist"
            ));

        User user = User.builder()
            .fullName(request.fullName().trim())
            .email(email)
            .phoneNumber(request.phoneNumber())
            .passwordHash(passwordEncoder.encode(request.password()))
            .authProvider(AuthProvider.EMAIL_PASSWORD)
            .accountStatus(AccountStatus.ACTIVE)
            .emailVerified(false)
            .roles(Set.of(defaultRole))
            .build();

        User savedUser = userRepository.save(user);

        return createAuthenticationResponse(
            savedUser,
            deviceId,
            deviceName,
            platform,
            ipAddress
        );
    }

    // Email and password login

    @Transactional
    public AuthResponse login(
        LoginRequest request,
        String ipAddress
    ) {

        String email = normalizeEmail(request.email());

        User user = userService.getUserEntityByEmail(email);

        if (user.getAuthProvider() != AuthProvider.EMAIL_PASSWORD) {
            throw new InvalidCredentialsException(
                "Invalid email or password"
            );
        }

        if (!passwordEncoder.matches(
            request.password(),
            user.getPasswordHash()
        )) {
            throw new InvalidCredentialsException(
                "Invalid email or password"
            );
        }

        ensureAccountIsActive(user);

        return createAuthenticationResponse(
            user,
            request.deviceId(),
            request.deviceName(),
            request.platform(),
            ipAddress
        );
    }

    // Social login

    @Transactional
    public AuthResponse socialLogin(
        SocialLoginRequest request,
        String ipAddress
    ) {
        return socialAuthService.login(request, ipAddress);
    }

    // Refresh tokens

    @Transactional
    public AuthResponse refreshTokens(
        RefreshTokenRequest request
    ) {

        String oldRefreshToken = request.refreshToken();

        String oldRefreshTokenHash =
            tokenService.hashRefreshToken(oldRefreshToken);

        Session session = sessionService
            .getActiveSessionByRefreshTokenHash(oldRefreshTokenHash)
            .orElseThrow(() -> new InvalidTokenException(
                "Invalid refresh token"
            ));

        if (session.getRefreshTokenExpiresAt().isBefore(Instant.now())) {
            sessionService.revokeSession(
                session.getId(),
                session.getUserId(),
                "REFRESH_TOKEN_EXPIRED"
            );

            throw new InvalidTokenException(
                "Refresh token has expired"
            );
        }

        User user = userService.getUserEntityById(
            session.getUserId()
        );

        ensureAccountIsActive(user);

        Set<String> roles = extractRoles(user);

        TokenPair newTokens = tokenService.generateTokens(
            user.getId(),
            roles
        );

        sessionService.rotateRefreshToken(
            session.getId(),
            newTokens.refreshTokenHash(),
            newTokens.refreshTokenExpiresAt()
        );

        return buildAuthResponse(user, newTokens);
    }

    // Logout current session

    @Transactional
    public void logout(LogoutRequest request) {

        String refreshTokenHash =
            tokenService.hashRefreshToken(request.refreshToken());

        sessionService.revokeByRefreshTokenHash(
            refreshTokenHash,
            LOGOUT_REASON
        );
    }

    // Logout all sessions

    @Transactional
    public void logoutAll(UUID userId) {

        sessionService.revokeAllSessions(
            userId,
            LOGOUT_ALL_REASON
        );
    }

    // Private helpers

    private AuthResponse createAuthenticationResponse(
        User user,
        String deviceId,
        String deviceName,
        String platform,
        String ipAddress
    ) {

        Set<String> roles = extractRoles(user);

        TokenPair tokens = tokenService.generateTokens(
            user.getId(),
            roles
        );

        sessionService.createSession(
            user.getId(),
            deviceId,
            deviceName,
            platform,
            tokens.refreshTokenHash(),
            tokens.refreshTokenExpiresAt(),
            ipAddress
        );

        return buildAuthResponse(user, tokens);
    }

    private AuthResponse buildAuthResponse(
        User user,
        TokenPair tokens
    ) {

        TokenResponse tokenResponse = new TokenResponse(
            tokens.accessToken(),
            tokens.refreshToken(),
            "Bearer",
            tokens.accessTokenExpiresAt(),
            tokens.refreshTokenExpiresAt()
        );

        return new AuthResponse(
            tokenResponse,
            UserMapper.toPrivateDto(user)
        );
    }

    private Set<String> extractRoles(User user) {

        return user.getRoles()
            .stream()
            .map(Role::getName)
            .collect(Collectors.toSet());
    }

    private void ensureAccountIsActive(User user) {

        if (user.getAccountStatus() != AccountStatus.ACTIVE) {
            if (user.getAccountStatus() == AccountStatus.SUSPENDED) {
                throw new AccountSuspendedException("Account is suspended");
            }
            throw new com.resqnow.auth.exception.AccountDisabledException(
                "Account is disabled"
            );
        }
    }

    private String normalizeEmail(String email) {

        return email.trim().toLowerCase(Locale.ROOT);
    }
}
