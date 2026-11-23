
package com.resqnow.auth.service.social;

import com.google.api.client.googleapis.auth.oauth2.GoogleIdToken;
import com.google.api.client.googleapis.auth.oauth2.GoogleIdTokenVerifier;
import com.google.api.client.http.javanet.NetHttpTransport;
import com.google.api.client.json.gson.GsonFactory;

import com.resqnow.auth.config.SocialAuthProperties;
import com.resqnow.auth.enums.AuthProvider;
import com.resqnow.auth.exception.InvalidSocialTokenException;
import com.resqnow.auth.model.SocialUserInfo;

import lombok.RequiredArgsConstructor;

import org.springframework.stereotype.Component;

import java.io.IOException;
import java.security.GeneralSecurityException;
import java.util.List;

@Component
@RequiredArgsConstructor
public class GoogleTokenVerifier implements SocialTokenVerifier {

    private final SocialAuthProperties properties;

    @Override
    public AuthProvider provider() {
        return AuthProvider.GOOGLE;
    }

    @Override
    public SocialUserInfo verify(String token) {

        try {
            GoogleIdTokenVerifier verifier =
                new GoogleIdTokenVerifier.Builder(
                    new NetHttpTransport(),
                    GsonFactory.getDefaultInstance()
                )
                .setAudience(
                    List.of(properties.getGoogle().getClientId())
                )
                .build();

            GoogleIdToken idToken = verifier.verify(token);

            if (idToken == null) {
                throw new InvalidSocialTokenException(
                    "Invalid Google ID token"
                );
            }

            GoogleIdToken.Payload payload = idToken.getPayload();

            String subject = payload.getSubject();
            String email = payload.getEmail();
            Boolean emailVerified = payload.getEmailVerified();
            String fullName = (String) payload.get("name");

            if (subject == null || email == null || fullName == null) {
                throw new InvalidSocialTokenException(
                    "Incomplete Google account information"
                );
            }

            return new SocialUserInfo(
                subject,
                email,
                Boolean.TRUE.equals(emailVerified),
                fullName
            );

        } catch (GeneralSecurityException | IOException e) {
            throw new InvalidSocialTokenException(
                "Unable to verify Google ID token"
            );
        }
    }
}
