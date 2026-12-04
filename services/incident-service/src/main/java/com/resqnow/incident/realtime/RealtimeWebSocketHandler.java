package com.resqnow.incident.realtime;

import com.resqnow.incident.dto.response.ResponderTrackingDto;
import com.resqnow.incident.enums.DispatchStatus;
import com.resqnow.incident.enums.IncidentStatus;
import com.resqnow.incident.enums.ResponderStatus;
import com.resqnow.incident.model.CurrentUser;
import com.resqnow.incident.security.JwtService;
import com.resqnow.incident.service.IncidentAccessChecker;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jws;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.time.Instant;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

@Slf4j
@Component
@RequiredArgsConstructor
public class RealtimeWebSocketHandler extends TextWebSocketHandler {

    private static final String BEARER_PREFIX = "Bearer ";

    private final JwtService jwtService;
    private final IncidentAccessChecker accessChecker;
    private final ObjectMapper objectMapper;

    private final Map<String, WebSocketSession> sessions = new ConcurrentHashMap<>();
    private final Map<String, CurrentUser> authenticatedUsers = new ConcurrentHashMap<>();
    private final Map<UUID, Set<String>> incidentSubscribers = new ConcurrentHashMap<>();
    private final Map<UUID, AtomicLong> incidentSequences = new ConcurrentHashMap<>();

    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        sessions.put(session.getId(), session);

        String authHeader = session.getHandshakeHeaders().getFirst("Authorization");
        if (authHeader != null && authHeader.startsWith(BEARER_PREFIX)) {
            authenticateSession(session, authHeader.substring(BEARER_PREFIX.length()).trim(), false);
        }
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) {
        try {
            JsonNode root = objectMapper.readTree(message.getPayload());
            String type = root.path("type").asString("");

            switch (type) {
                case "AUTH" -> {
                    String token = root.path("token").asString("");
                    authenticateSession(session, token, true);
                }
                case "SUBSCRIBE" -> handleSubscribe(session, root.path("incidentId").asString(""));
                case "UNSUBSCRIBE" -> handleUnsubscribe(session, root.path("incidentId").asString(""));
                case "PING" -> sendJson(session, Map.of("type", "PONG", "timestamp", Instant.now().toString()));
                default -> sendError(session, "UNSUPPORTED_MESSAGE", "Unsupported message type");
            }
        } catch (Exception ex) {
            sendError(session, "INVALID_MESSAGE", "Invalid JSON payload");
        }
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        String sessionId = session.getId();
        sessions.remove(sessionId);
        authenticatedUsers.remove(sessionId);
        incidentSubscribers.values().forEach(subs -> subs.remove(sessionId));
    }

    private void authenticateSession(WebSocketSession session, String token, boolean sendAck) {
        if (token == null || token.isBlank()) {
            sendError(session, "UNAUTHORIZED", "Missing access token");
            return;
        }
        try {
            Jws<Claims> jwt = jwtService.validateAccessToken(token);
            Claims claims = jwt.getPayload();
            UUID userId = jwtService.extractUserId(claims);
            boolean isAdmin = hasAdminRole(claims);
            CurrentUser user = new CurrentUser(userId, isAdmin);
            authenticatedUsers.put(session.getId(), user);
            if (sendAck) {
                sendJson(session, Map.of(
                    "type", "AUTHENTICATED",
                    "userId", userId.toString()
                ));
            }
        } catch (Exception ex) {
            authenticatedUsers.remove(session.getId());
            sendError(session, "UNAUTHORIZED", "Invalid or expired access token");
        }
    }

    private void handleSubscribe(WebSocketSession session, String incidentIdStr) {
        CurrentUser user = authenticatedUsers.get(session.getId());
        if (user == null) {
            sendError(session, "UNAUTHORIZED", "Authenticate before subscribing");
            return;
        }
        UUID incidentId;
        try {
            incidentId = UUID.fromString(incidentIdStr);
        } catch (Exception ex) {
            sendError(session, "BAD_REQUEST", "Invalid incidentId");
            return;
        }

        if (!accessChecker.canView(incidentId, user)) {
            sendError(session, "FORBIDDEN", "You are not allowed to subscribe to this incident");
            return;
        }

        incidentSubscribers
            .computeIfAbsent(incidentId, ignored -> ConcurrentHashMap.newKeySet())
            .add(session.getId());

        sendJson(session, Map.of(
            "type", "SUBSCRIBED",
            "incidentId", incidentId.toString()
        ));
    }

    private void handleUnsubscribe(WebSocketSession session, String incidentIdStr) {
        try {
            UUID incidentId = UUID.fromString(incidentIdStr);
            Set<String> subs = incidentSubscribers.get(incidentId);
            if (subs != null) {
                subs.remove(session.getId());
            }
        } catch (Exception ignored) {
        }
    }

    public void broadcastIncidentUpdated(
        UUID incidentId,
        IncidentStatus status,
        DispatchStatus dispatchStatus,
        Integer notifiedRespondersCount,
        UUID responderId,
        ResponderStatus responderStatus
    ) {
        long seq = nextSequence(incidentId);
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("type", "incident.updated");
        payload.put("eventId", UUID.randomUUID().toString());
        payload.put("sequence", seq);
        payload.put("incidentId", incidentId.toString());
        if (status != null) payload.put("status", status.name());
        if (dispatchStatus != null) payload.put("dispatchStatus", dispatchStatus.name());
        if (notifiedRespondersCount != null) payload.put("notifiedRespondersCount", notifiedRespondersCount);
        if (responderId != null) payload.put("responderId", responderId.toString());
        if (responderStatus != null) payload.put("responderStatus", responderStatus.name());
        payload.put("occurredAt", Instant.now().toString());

        broadcastToIncident(incidentId, payload);
    }

    public void broadcastResponderLocationUpdated(UUID incidentId, ResponderTrackingDto tracking) {
        long seq = Math.max(nextSequence(incidentId), tracking.sequence());
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("type", "responder.location.updated");
        payload.put("eventId", UUID.randomUUID().toString());
        payload.put("sequence", seq);
        payload.put("incidentId", incidentId.toString());
        if (tracking.missionId() != null) payload.put("missionId", tracking.missionId().toString());
        payload.put("responderId", tracking.responderId().toString());
        payload.put("status", tracking.status().name());
        if (tracking.position() != null) payload.put("position", tracking.position());
        if (tracking.distanceDirectMeters() != null) payload.put("distanceDirectMeters", tracking.distanceDirectMeters());
        if (tracking.routeGeoJson() != null) payload.put("routeGeoJson", tracking.routeGeoJson());
        if (tracking.routeLengthMeters() != null) payload.put("routeLengthMeters", tracking.routeLengthMeters());

        broadcastToIncident(incidentId, payload);
    }

    private void broadcastToIncident(UUID incidentId, Map<String, Object> payload) {
        Set<String> subs = incidentSubscribers.get(incidentId);
        if (subs == null || subs.isEmpty()) {
            return;
        }
        String json;
        try {
            json = objectMapper.writeValueAsString(payload);
        } catch (Exception ex) {
            log.warn("Failed to serialize WS payload for incident {}", incidentId, ex);
            return;
        }
        TextMessage msg = new TextMessage(json);
        for (String sessionId : subs) {
            WebSocketSession session = sessions.get(sessionId);
            if (session == null || !session.isOpen()) {
                subs.remove(sessionId);
                continue;
            }
            try {
                synchronized (session) {
                    session.sendMessage(msg);
                }
            } catch (IOException ex) {
                log.debug("Failed to send WS message to session {}", sessionId, ex);
            }
        }
    }

    private long nextSequence(UUID incidentId) {
        return incidentSequences
            .computeIfAbsent(incidentId, ignored -> new AtomicLong(0))
            .incrementAndGet();
    }

    private void sendError(WebSocketSession session, String code, String message) {
        sendJson(session, Map.of(
            "type", "ERROR",
            "code", code,
            "message", message
        ));
    }

    private void sendJson(WebSocketSession session, Object payload) {
        if (session == null || !session.isOpen()) {
            return;
        }
        try {
            String json = objectMapper.writeValueAsString(payload);
            synchronized (session) {
                session.sendMessage(new TextMessage(json));
            }
        } catch (Exception ex) {
            log.debug("Failed to send WS message", ex);
        }
    }

    private boolean hasAdminRole(Claims claims) {
        Object rawRoles = claims.get("roles");
        if (!(rawRoles instanceof Collection<?> roleCollection)) {
            return false;
        }
        return roleCollection.stream()
            .filter(String.class::isInstance)
            .map(String.class::cast)
            .anyMatch(r -> "ADMIN".equalsIgnoreCase(r) || "ROLE_ADMIN".equalsIgnoreCase(r));
    }
}
