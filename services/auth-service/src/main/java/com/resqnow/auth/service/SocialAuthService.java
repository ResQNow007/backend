
package com.resqnow.auth.service;

import com.resqnow.auth.dto.request.auth.SocialLoginRequest;
import com.resqnow.auth.dto.response.auth.AuthResponse;
import com.resqnow.auth.dto.response.auth.TokenResponse;

import com.resqnow.auth.entity.Role;
import com.resqnow.auth.entity.User;
import com.resqnow.auth.exception.AccountSuspendedException;
import com.resqnow.auth.exception.AccountDisabledException;

import com.resqnow.auth.enums.AccountStatus;
import com.resqnow.auth.enums.AuthProvider;

import com.resqnow.auth.exception.SocialAccountConflictException;

import com.resqnow.auth.mapper.UserMapper;

import com.resqnow.auth.model.SocialUserInfo;
import com.resqnow.auth.model.TokenPair;

import com.resqnow.auth.repository.RoleRepository;
import com.resqnow.auth.repository.UserRepository;

import com.resqnow.auth.service.social.SocialTokenVerifier;

import lombok.RequiredArgsConstructor;

import org.springframework.stereotype.Service;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class SocialAuthService {

    private static final String DEFAULT_ROLE = "USER";

    private final List<SocialTokenVerifier> verifiers;

    private final UserRepository userRepository;
    private final RoleRepository roleRepository;

    private final TokenService tokenService;
    private final SessionService sessionService;

    public AuthResponse login(
        SocialLoginRequest request,
        String ipAddress
    ) {

        AuthProvider provider = request.provider();

        if (provider == AuthProvider.EMAIL_PASSWORD) {
            throw new com.resqnow.auth.exception.InvalidCredentialsException(
                "Email/password provider is not supported here"
            );
        }

        SocialTokenVerifier verifier = verifiers.stream()
            .filter(v -> v.provider() == provider)
            .findFirst()
            .orElseThrow(() -> new com.resqnow.auth.exception.InvalidCredentialsException(
                "Unsupported authentication provider"
            ));

        // Verify the token with the external provider.
        SocialUserInfo socialUser = verifier.verify(request.token());

        String normalizedEmail = socialUser.email()
            .trim()
            .toLowerCase(Locale.ROOT);

        // First, search by the external provider identity.
        User user = userRepository
            .findByAuthProviderAndProviderUserId(
                provider,
                socialUser.providerUserId()
            )
            .orElse(null);

        if (user == null) {

            // Prevent automatic account linking.
            if (userRepository.existsByEmail(normalizedEmail)) {
                throw new SocialAccountConflictException(
                    "An account already exists with this email. "
                    + "Use your original authentication method."
                );
            }

            user = createSocialUser(
                provider,
                socialUser,
                normalizedEmail
            );
        }

        // Prevent suspended or banned accounts from logging in.
        if (user.getAccountStatus() != AccountStatus.ACTIVE) {
            if (user.getAccountStatus() == AccountStatus.SUSPENDED) {
                throw new AccountSuspendedException("Account is suspended");
            }
            throw new AccountDisabledException("Account is disabled");
        }

        return generateAuthenticationResponse(
            user,
            request,
            ipAddress
        );
    }

    private User createSocialUser(
        AuthProvider provider,
        SocialUserInfo socialUser,
        String normalizedEmail
    ) {

        Role defaultRole = roleRepository.findByName(DEFAULT_ROLE)
            .orElseThrow(() -> new IllegalStateException(
                "Default role USER does not exist"
            ));

        User user = User.builder()
            .fullName(socialUser.fullName())
            .email(normalizedEmail)
            .accountStatus(AccountStatus.ACTIVE)
            .authProvider(provider)
            .providerUserId(socialUser.providerUserId())
            .emailVerified(socialUser.emailVerified())
            .passwordHash(null)
            .roles(new HashSet<>(Set.of(defaultRole)))
            .build();

        return userRepository.save(user);
    }

    private AuthResponse generateAuthenticationResponse(
        User user,
        SocialLoginRequest request,
        String ipAddress
    ) {

        Set<String> roles = user.getRoles()
            .stream()
            .map(Role::getName)
            .collect(java.util.stream.Collectors.toSet());

        // Generate access token and opaque refresh token.
        TokenPair tokenPair = tokenService.generateTokens(
            user.getId(),
            roles
        );

        // Create a session using the refresh token hash.
        sessionService.createSession(
            user.getId(),
            request.deviceId(),
            request.deviceName(),
            request.platform(),
            tokenPair.refreshTokenHash(),
            tokenPair.refreshTokenExpiresAt(),
            ipAddress
        );

        TokenResponse tokenResponse = new TokenResponse(
            tokenPair.accessToken(),
            tokenPair.refreshToken(),
            "Bearer",
            tokenPair.accessTokenExpiresAt(),
            tokenPair.refreshTokenExpiresAt()
        );

        return new AuthResponse(
            tokenResponse,
            UserMapper.toPrivateDto(user)
        );
    }
}
