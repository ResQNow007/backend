
package com.resqnow.auth.service.social;


import com.resqnow.auth.config.SocialAuthProperties;
import com.resqnow.auth.enums.AuthProvider;
import com.resqnow.auth.exception.InvalidSocialTokenException;
import com.resqnow.auth.model.SocialUserInfo;

import lombok.RequiredArgsConstructor;

import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import java.nio.charset.StandardCharsets;
import java.util.HexFormat;

import com.fasterxml.jackson.databind.JsonNode;

@Component
@RequiredArgsConstructor
public class FacebookTokenVerifier implements SocialTokenVerifier {

    private final SocialAuthProperties properties;

    private final RestClient restClient = RestClient.builder().build();

    @Override
    public AuthProvider provider() {
        return AuthProvider.FACEBOOK;
    }

    @Override
    public SocialUserInfo verify(String token) {

        try {
            String verifiedUserId = verifyAccessToken(token);

            JsonNode user = fetchUserInfo(token, verifiedUserId);

            String userId = user.path("id").asText(null);
            String email = user.path("email").asText(null);
            String fullName = user.path("name").asText(null);

            if (userId == null || email == null || fullName == null) {
                throw new InvalidSocialTokenException(
                    "Incomplete Facebook account information"
                );
            }

            return new SocialUserInfo(
                userId,
                email,
                false,
                fullName
            );

        } catch (InvalidSocialTokenException e) {
            throw e;
        } catch (Exception e) {
            throw new InvalidSocialTokenException(
                "Unable to verify Facebook access token"
            );
        }
    }

    private String verifyAccessToken(String token) {

        String appAccessToken =
            properties.getFacebook().getAppId()
            + "|"
            + properties.getFacebook().getAppSecret();

        JsonNode response = restClient.get()
            .uri(uriBuilder -> uriBuilder
                .scheme("https")
                .host("graph.facebook.com")
                .path("/{version}/debug_token")
                .queryParam("input_token", token)
                .queryParam("access_token", appAccessToken)
                .build(properties.getFacebook().getGraphApiVersion())
            )
            .retrieve()
            .body(JsonNode.class);

        if (response == null) {
            throw new InvalidSocialTokenException(
                "Empty Facebook token verification response"
            );
        }

        JsonNode data = response.path("data");

        String appId = data.path("app_id").asText();
        String userId = data.path("user_id").asText();

        if (!data.path("is_valid").asBoolean(false)
            || !properties.getFacebook().getAppId().equals(appId)
            || userId.isBlank()) {

            throw new InvalidSocialTokenException(
                "Invalid Facebook access token"
            );
        }

        return userId;
    }

    private JsonNode fetchUserInfo(String token, String expectedUserId) {

        String appSecretProof = generateAppSecretProof(token);

        JsonNode user = restClient.get()
            .uri(uriBuilder -> uriBuilder
                .scheme("https")
                .host("graph.facebook.com")
                .path("/{version}/me")
                .queryParam("fields", "id,name,email")
                .queryParam("access_token", token)
                .queryParam("appsecret_proof", appSecretProof)
                .build(properties.getFacebook().getGraphApiVersion())
            )
            .retrieve()
            .body(JsonNode.class);

        if (user == null
            || !expectedUserId.equals(user.path("id").asText())) {

            throw new InvalidSocialTokenException(
                "Facebook identity verification failed"
            );
        }

        return user;
    }

    private String generateAppSecretProof(String token) {

        try {
            Mac mac = Mac.getInstance("HmacSHA256");

            SecretKeySpec key = new SecretKeySpec(
                properties.getFacebook()
                    .getAppSecret()
                    .getBytes(StandardCharsets.UTF_8),
                "HmacSHA256"
            );

            mac.init(key);

            byte[] hash = mac.doFinal(
                token.getBytes(StandardCharsets.UTF_8)
            );

            return HexFormat.of().formatHex(hash);

        } catch (Exception e) {
            throw new IllegalStateException(
                "Unable to generate Facebook app secret proof",
                e
            );
        }
    }
}
