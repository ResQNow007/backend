package com.resqnow.incident.dto.response;

import com.resqnow.incident.enums.DispatchStatus;
import com.resqnow.incident.enums.IncidentStatus;

import java.util.List;
import java.util.UUID;

public record IncidentTrackingResponse(
    UUID incidentId,
    IncidentStatus status,
    DispatchStatus dispatchStatus,
    Integer notifiedRespondersCount,
    List<ResponderTrackingDto> responders
) {
}
