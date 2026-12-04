package com.resqnow.incident.controller;

import com.resqnow.incident.config.SecurityConfig;
import com.resqnow.incident.dto.response.IncidentTrackingResponse;
import com.resqnow.incident.enums.DispatchStatus;
import com.resqnow.incident.enums.IncidentStatus;
import com.resqnow.incident.exception.GlobalExceptionHandler;
import com.resqnow.incident.exception.UnauthorizedOperationException;
import com.resqnow.incident.model.CurrentUser;
import com.resqnow.incident.security.JwtAuthenticationFilter;
import com.resqnow.incident.security.JwtService;
import com.resqnow.incident.security.RestAccessDeniedHandler;
import com.resqnow.incident.security.RestAuthenticationEntryPoint;
import com.resqnow.incident.service.IncidentService;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jws;
import io.jsonwebtoken.impl.DefaultClaims;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(IncidentController.class)
@Import({
    SecurityConfig.class,
    JwtAuthenticationFilter.class,
    RestAuthenticationEntryPoint.class,
    RestAccessDeniedHandler.class,
    GlobalExceptionHandler.class
})
class IncidentControllerSecurityTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private IncidentService incidentService;

    @MockitoBean
    private JwtService jwtService;

    private UUID incidentId;
    private UUID ownerId;
    private UUID strangerId;
    private UUID responderId;

    @BeforeEach
    void setUp() {
        incidentId = UUID.randomUUID();
        ownerId = UUID.randomUUID();
        strangerId = UUID.randomUUID();
        responderId = UUID.randomUUID();

        mockToken("owner-token", ownerId, List.of("USER"));
        mockToken("stranger-token", strangerId, List.of("USER"));
        mockToken("responder-token", responderId, List.of("USER", "RESPONDER"));
    }

    @SuppressWarnings("unchecked")
    private void mockToken(String rawToken, UUID userId, List<String> roles) {
        Claims claims = new DefaultClaims(Map.of(
            "sub", userId.toString(),
            "roles", roles,
            "token_type", "access"
        ));
        Jws<Claims> jws = mock(Jws.class);
        when(jws.getPayload()).thenReturn(claims);
        when(jwtService.validateAccessToken(rawToken)).thenReturn(jws);
        when(jwtService.extractUserId(claims)).thenReturn(userId);
    }

    @Test
    void unauthenticatedRequestsReturnUnauthorized() throws Exception {
        mockMvc.perform(get("/api/v1/incidents/{incidentId}/tracking", incidentId))
            .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/v1/incidents/{incidentId}/security-perimeter", incidentId))
            .andExpect(status().isUnauthorized());
    }

    @Test
    void regularUserCannotCallNearbyOrAccessOthersTrackingAndPerimeter() throws Exception {
        when(incidentService.getSecurityPerimeter(eq(incidentId), eq(500.0d), any(CurrentUser.class)))
            .thenThrow(new UnauthorizedOperationException("You cannot access this incident"));
        when(incidentService.getTracking(eq(incidentId), any(CurrentUser.class)))
            .thenThrow(new UnauthorizedOperationException("You cannot access this incident"));

        mockMvc.perform(get("/api/v1/incidents/nearby")
                .param("latitude", "33.5731")
                .param("longitude", "-7.5898")
                .header("Authorization", "Bearer stranger-token"))
            .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/incidents/interventions")
                .header("Authorization", "Bearer stranger-token"))
            .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/incidents/{incidentId}/security-perimeter", incidentId)
                .header("Authorization", "Bearer stranger-token"))
            .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/incidents/{incidentId}/tracking", incidentId)
                .header("Authorization", "Bearer stranger-token"))
            .andExpect(status().isForbidden());
    }

    @Test
    void ownerReceivesTypedGeoJsonPerimeterAndTrackingSnapshot() throws Exception {
        when(incidentService.getSecurityPerimeter(eq(incidentId), eq(500.0d), any(CurrentUser.class)))
            .thenReturn(objectMapper.readTree("{\"type\":\"Polygon\",\"coordinates\":[[[0,0],[1,0],[1,1],[0,0]]]}"));
        when(incidentService.getTracking(eq(incidentId), any(CurrentUser.class)))
            .thenReturn(new IncidentTrackingResponse(
                incidentId,
                IncidentStatus.IN_PROGRESS,
                DispatchStatus.DISPATCHED,
                2,
                List.of()
            ));

        mockMvc.perform(get("/api/v1/incidents/{incidentId}/security-perimeter", incidentId)
                .header("Authorization", "Bearer owner-token"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.type").value("Polygon"));

        mockMvc.perform(get("/api/v1/incidents/{incidentId}/tracking", incidentId)
                .header("Authorization", "Bearer owner-token"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.incidentId").value(incidentId.toString()))
            .andExpect(jsonPath("$.dispatchStatus").value("DISPATCHED"))
            .andExpect(jsonPath("$.notifiedRespondersCount").value(2));
    }

    @Test
    void responderCanQueryNearbyIncidents() throws Exception {
        when(incidentService.findActiveIncidentsNearby(33.5731, -7.5898, 10.0))
            .thenReturn(List.of());
        when(incidentService.getMyInterventions(responderId))
            .thenReturn(List.of());

        mockMvc.perform(get("/api/v1/incidents/nearby")
                .param("latitude", "33.5731")
                .param("longitude", "-7.5898")
                .header("Authorization", "Bearer responder-token"))
            .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/incidents/interventions")
                .header("Authorization", "Bearer responder-token"))
            .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/incidents/in-zone")
                .param("zoneId", UUID.randomUUID().toString())
                .header("Authorization", "Bearer responder-token"))
            .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/incidents/in-zone")
                .header("Authorization", "Bearer stranger-token"))
            .andExpect(status().isForbidden());
    }
}
