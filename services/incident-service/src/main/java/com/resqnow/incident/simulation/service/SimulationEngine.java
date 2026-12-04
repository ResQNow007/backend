package com.resqnow.incident.simulation.service;

import com.resqnow.incident.simulation.enums.SimulationStatus;
import com.resqnow.incident.simulation.repository.SimulationRunRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.UUID;

/**
 * Horloge de la simulation : toutes les secondes, fait avancer chaque simulation en cours.
 * Chaque simulation est traitée dans sa propre transaction (via {@link SimulationService#tick}).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SimulationEngine {

    private final SimulationRunRepository runRepository;
    private final SimulationService simulationService;

    @Scheduled(fixedDelay = 1000, initialDelay = 5000)
    public void tickRunningSimulations() {
        for (UUID id : runRepository.findIdsByStatus(SimulationStatus.RUNNING)) {
            try {
                simulationService.tick(id);
            } catch (Exception ex) {
                log.warn("Simulation {} tick failed: {}", id, ex.getMessage());
            }
        }
    }
}
