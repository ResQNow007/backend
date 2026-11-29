package com.resqnow.incident.mapper;

import com.resqnow.incident.dto.response.IncidentResponderResponse;
import com.resqnow.incident.dto.response.IncidentResponse;
import com.resqnow.incident.entity.Incident;
import com.resqnow.incident.entity.IncidentResponder;

public final class IncidentMapper {

    private IncidentMapper() {
    }

    public static IncidentResponse toResponse(Incident incident) {
        return new IncidentResponse(
            incident.getId(),
            incident.getUserId(),
            incident.getDescription(),
            incident.getLatitude(),
            incident.getLongitude(),
            incident.getStatus(),
            incident.getCreatedAt(),
            incident.getResolvedAt()
        );
    }

    public static IncidentResponderResponse toResponderResponse(IncidentResponder responder) {
        return new IncidentResponderResponse(
            responder.getResponderId(),
            responder.getStatus(),
            responder.getAcceptedAt(),
            responder.getArrivedAt()
        );
    }
}
