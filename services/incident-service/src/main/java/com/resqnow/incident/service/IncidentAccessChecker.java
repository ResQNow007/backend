package com.resqnow.incident.service;

import com.resqnow.incident.entity.Incident;
import com.resqnow.incident.model.CurrentUser;
import com.resqnow.incident.repository.IncidentRepository;
import com.resqnow.incident.repository.IncidentResponderRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Component
@RequiredArgsConstructor
public class IncidentAccessChecker {

    private final IncidentRepository incidentRepository;
    private final IncidentResponderRepository responderRepository;

    @Transactional(readOnly = true)
    public boolean canView(UUID incidentId, CurrentUser currentUser) {
        if (currentUser == null || currentUser.id() == null) {
            return false;
        }
        Incident incident = incidentRepository.findById(incidentId).orElse(null);
        if (incident == null) {
            return false;
        }
        if (currentUser.administrator() || incident.getUserId().equals(currentUser.id())) {
            return true;
        }
        return responderRepository.existsByIncidentIdAndResponderId(incidentId, currentUser.id());
    }
}
