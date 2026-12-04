package com.resqnow.auth;

import com.resqnow.auth.entity.Role;
import com.resqnow.auth.entity.Session;
import com.resqnow.auth.entity.User;
import com.resqnow.auth.enums.AccountStatus;
import com.resqnow.auth.enums.AuthProvider;
import com.resqnow.auth.repository.RoleRepository;
import com.resqnow.auth.repository.SessionRepository;
import com.resqnow.auth.repository.UserRepository;
import com.resqnow.auth.security.JwtService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
class AuthSecurityIntegrationTest {

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private RoleRepository roleRepository;

    @Autowired
    private SessionRepository sessionRepository;

    private MockMvc mockMvc;

    private User regularUser;
    private User otherUser;
    private User adminUser;
    private Role adminRole;
    private Role responderRole;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders
            .webAppContextSetup(context)
            .apply(SecurityMockMvcConfigurers.springSecurity())
            .build();

        adminRole = roleRepository.findByName("ADMIN").orElseThrow();
        responderRole = roleRepository.findByName("RESPONDER").orElseThrow();
        Role userRole = roleRepository.findByName("USER").orElseThrow();

        regularUser = userRepository.save(User.builder()
            .fullName("Regular User")
            .email("user-" + UUID.randomUUID() + "@test.local")
            .passwordHash("hash")
            .accountStatus(AccountStatus.ACTIVE)
            .authProvider(AuthProvider.EMAIL_PASSWORD)
            .roles(Set.of(userRole))
            .build());

        otherUser = userRepository.save(User.builder()
            .fullName("Other User")
            .email("other-" + UUID.randomUUID() + "@test.local")
            .passwordHash("hash")
            .accountStatus(AccountStatus.ACTIVE)
            .authProvider(AuthProvider.EMAIL_PASSWORD)
            .roles(Set.of(userRole))
            .build());

        adminUser = userRepository.save(User.builder()
            .fullName("Admin User")
            .email("admin-" + UUID.randomUUID() + "@test.local")
            .passwordHash("hash")
            .accountStatus(AccountStatus.ACTIVE)
            .authProvider(AuthProvider.EMAIL_PASSWORD)
            .roles(Set.of(adminRole, userRole))
            .build());
    }

    private String tokenFor(UUID userId, Set<String> roles) {
        Instant now = Instant.now();
        return jwtService.generateAccessToken(userId, roles, now, now.plus(10, ChronoUnit.MINUTES));
    }

    @Test
    void regularUserIsForbiddenFromRbacEndpointsAndCannotSelfEscalate() throws Exception {
        String userToken = tokenFor(regularUser.getId(), Set.of("USER"));

        mockMvc.perform(get("/api/v1/roles")
                .header("Authorization", "Bearer " + userToken))
            .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/v1/roles")
                .header("Authorization", "Bearer " + userToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"HACKER\",\"description\":\"illegal\"}"))
            .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/v1/roles/{roleId}/users/{userId}", adminRole.getId(), regularUser.getId())
                .header("Authorization", "Bearer " + userToken))
            .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/permissions")
                .header("Authorization", "Bearer " + userToken))
            .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/v1/permissions")
                .header("Authorization", "Bearer " + userToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"ALL\",\"description\":\"illegal\"}"))
            .andExpect(status().isForbidden());
    }

    @Test
    void userCanReadOwnProfileByIdButCannotReadAnotherUsersProfile() throws Exception {
        String userToken = tokenFor(regularUser.getId(), Set.of("USER"));
        String adminToken = tokenFor(adminUser.getId(), Set.of("ADMIN"));

        mockMvc.perform(get("/api/v1/users/{userId}", regularUser.getId())
                .header("Authorization", "Bearer " + userToken))
            .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/users/{userId}", otherUser.getId())
                .header("Authorization", "Bearer " + userToken))
            .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/users/{userId}", otherUser.getId())
                .header("Authorization", "Bearer " + adminToken))
            .andExpect(status().isOk());
    }

    @Test
    void adminCannotModifyOwnRolesAndModifyingTargetRolesRevokesTargetSessions() throws Exception {
        String adminToken = tokenFor(adminUser.getId(), Set.of("ADMIN"));

        // Self-modification must be rejected
        mockMvc.perform(post("/api/v1/roles/{roleId}/users/{userId}", responderRole.getId(), adminUser.getId())
                .header("Authorization", "Bearer " + adminToken))
            .andExpect(status().isForbidden());

        mockMvc.perform(put("/api/v1/admin/users/{userId}/roles", adminUser.getId())
                .header("Authorization", "Bearer " + adminToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"roles\":[\"USER\"]}"))
            .andExpect(status().isForbidden());

        // Create active session for otherUser
        Session session = sessionRepository.save(Session.builder()
            .userId(otherUser.getId())
            .deviceId("dev-1")
            .deviceName("Phone")
            .platform("ANDROID")
            .refreshTokenHash("hash-" + UUID.randomUUID())
            .refreshTokenExpiresAt(Instant.now().plus(7, ChronoUnit.DAYS))
            .lastUsedAt(Instant.now())
            .build());

        // Admin promotes otherUser to RESPONDER
        mockMvc.perform(post("/api/v1/roles/{roleId}/users/{userId}", responderRole.getId(), otherUser.getId())
                .header("Authorization", "Bearer " + adminToken))
            .andExpect(status().isNoContent());

        Session reloaded = sessionRepository.findById(session.getId()).orElseThrow();
        assertThat(reloaded.getRevokedAt()).isNotNull();
        assertThat(reloaded.getRevocationReason()).isEqualTo("ROLES_UPDATED");
    }
}
