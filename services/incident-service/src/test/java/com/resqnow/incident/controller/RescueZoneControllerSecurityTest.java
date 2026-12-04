package com.resqnow.incident.controller;

import com.resqnow.incident.config.SecurityConfig;
import com.resqnow.incident.dto.response.RescueZoneResponse;
import com.resqnow.incident.enums.RiskLevel;
import com.resqnow.incident.exception.GlobalExceptionHandler;
import com.resqnow.incident.security.JwtAuthenticationFilter;
import com.resqnow.incident.security.JwtService;
import com.resqnow.incident.security.RestAccessDeniedHandler;
import com.resqnow.incident.security.RestAuthenticationEntryPoint;
import com.resqnow.incident.service.RescueZoneService;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jws;
import io.jsonwebtoken.impl.DefaultClaims;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(RescueZoneController.class)
@Import({
    SecurityConfig.class,
    JwtAuthenticationFilter.class,
    RestAuthenticationEntryPoint.class,
    RestAccessDeniedHandler.class,
    GlobalExceptionHandler.class
})
class RescueZoneControllerSecurityTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private RescueZoneService rescueZoneService;

    @MockitoBean
    private JwtService jwtService;

    private UUID adminId;
    private UUID responderId;
    private UUID userId;
    private UUID zoneId;

    @BeforeEach
    void setUp() {
        adminId = UUID.randomUUID();
        responderId = UUID.randomUUID();
        userId = UUID.randomUUID();
        zoneId = UUID.randomUUID();

        mockToken("admin-token", adminId, List.of("USER", "ADMIN"));
        mockToken("responder-token", responderId, List.of("USER", "RESPONDER"));
        mockToken("user-token", userId, List.of("USER"));
    }

    @SuppressWarnings("unchecked")
    private void mockToken(String rawToken, UUID id, List<String> roles) {
        Claims claims = new DefaultClaims(Map.of(
            "sub", id.toString(),
            "roles", roles,
            "token_type", "access"
        ));
        Jws<Claims> jws = mock(Jws.class);
        when(jws.getPayload()).thenReturn(claims);
        when(jwtService.validateAccessToken(rawToken)).thenReturn(jws);
        when(jwtService.extractUserId(claims)).thenReturn(id);
    }

    @Test
    void unauthenticatedRequestsReturnUnauthorized() throws Exception {
        mockMvc.perform(get("/api/v1/rescue-zones"))
            .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/v1/rescue-zones")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"))
            .andExpect(status().isUnauthorized());
    }

    @Test
    void regularUserIsForbiddenFromAllRescueZoneEndpoints() throws Exception {
        String body = """
            {
              "name": "Zone A",
              "riskLevel": "HIGH",
              "geometry": {"type":"Polygon","coordinates":[[[0,0],[1,0],[1,1],[0,1],[0,0]]]}
            }
            """;

        mockMvc.perform(get("/api/v1/rescue-zones")
                .header("Authorization", "Bearer user-token"))
            .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/rescue-zones/{id}", zoneId)
                .header("Authorization", "Bearer user-token"))
            .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/v1/rescue-zones")
                .header("Authorization", "Bearer user-token")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
            .andExpect(status().isForbidden());
    }

    @Test
    void responderCanReadZonesButCannotMutateThem() throws Exception {
        when(rescueZoneService.listZones(null, null, false)).thenReturn(List.of());

        mockMvc.perform(get("/api/v1/rescue-zones")
                .header("Authorization", "Bearer responder-token"))
            .andExpect(status().isOk());

        String body = """
            {
              "name": "Zone A",
              "riskLevel": "HIGH",
              "geometry": {"type":"Polygon","coordinates":[[[0,0],[1,0],[1,1],[0,1],[0,0]]]}
            }
            """;

        mockMvc.perform(post("/api/v1/rescue-zones")
                .header("Authorization", "Bearer responder-token")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
            .andExpect(status().isForbidden());

        mockMvc.perform(put("/api/v1/rescue-zones/{id}", zoneId)
                .header("Authorization", "Bearer responder-token")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
            .andExpect(status().isForbidden());

        mockMvc.perform(patch("/api/v1/rescue-zones/{id}/deactivate", zoneId)
                .header("Authorization", "Bearer responder-token"))
            .andExpect(status().isForbidden());
    }

    @Test
    void adminCanCreateUpdateAndDeactivateZone() throws Exception {
        var geo = objectMapper.readTree("{\"type\":\"Polygon\",\"coordinates\":[[[0,0],[1,0],[1,1],[0,1],[0,0]]]}");
        var resp = new RescueZoneResponse(
            zoneId, "Zone Centre", RiskLevel.CRITICAL, "Centre ville", true,
            Instant.now(), Instant.now(), adminId, geo
        );

        when(rescueZoneService.createZone(eq(adminId), any())).thenReturn(resp);
        when(rescueZoneService.deactivateZone(zoneId)).thenReturn(new RescueZoneResponse(
            zoneId, "Zone Centre", RiskLevel.CRITICAL, "Centre ville", false,
            resp.createdAt(), Instant.now(), adminId, geo
        ));

        String body = """
            {
              "name": "Zone Centre",
              "riskLevel": "CRITICAL",
              "description": "Centre ville",
              "geometry": {"type":"Polygon","coordinates":[[[0,0],[1,0],[1,1],[0,1],[0,0]]]}
            }
            """;

        mockMvc.perform(post("/api/v1/rescue-zones")
                .header("Authorization", "Bearer admin-token")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.name").value("Zone Centre"))
            .andExpect(jsonPath("$.riskLevel").value("CRITICAL"))
            .andExpect(jsonPath("$.active").value(true));

        mockMvc.perform(patch("/api/v1/rescue-zones/{id}/deactivate", zoneId)
                .header("Authorization", "Bearer admin-token"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.active").value(false));
    }
}
