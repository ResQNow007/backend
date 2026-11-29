package com.resqnow.incident.dto.request;

import com.resqnow.incident.enums.ResponderStatus;
import jakarta.validation.constraints.NotNull;

public record UpdateResponderStatusRequest(
    @NotNull(message = "Status is required")
    ResponderStatus status
) {
}
