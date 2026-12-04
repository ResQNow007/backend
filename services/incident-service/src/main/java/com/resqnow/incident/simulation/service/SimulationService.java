package com.resqnow.incident.simulation.service;

import com.resqnow.incident.entity.Incident;
import com.resqnow.incident.exception.InvalidIncidentStateException;
import com.resqnow.incident.exception.ResourceNotFoundException;
import com.resqnow.incident.repository.IncidentRepository;
import com.resqnow.incident.simulation.dto.CreateSimulationRequest;
import com.resqnow.incident.simulation.dto.SimulatedResponderDto;
import com.resqnow.incident.simulation.dto.SimulationResponse;
import com.resqnow.incident.simulation.dto.SimulationSummary;
import com.resqnow.incident.simulation.entity.SimulationRun;
import com.resqnow.incident.simulation.enums.SimulatedResponderStatus;
import com.resqnow.incident.simulation.enums.SimulationStatus;
import com.resqnow.incident.simulation.repository.SimulatedResponderRepository;
import com.resqnow.incident.simulation.repository.SimulatedResponderView;
import com.resqnow.incident.simulation.repository.SimulationRunRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.GeometryFactory;
import org.locationtech.jts.geom.Point;
import org.locationtech.jts.geom.PrecisionModel;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class SimulationService {

    private static final GeometryFactory WGS84 = new GeometryFactory(new PrecisionModel(), 4326);

    /** Au-delà, un pas est plafonné (ex. après une pause du serveur) pour éviter un saut brutal. */
    private static final double MAX_REAL_STEP_SECONDS = 3.0;

    private final SimulationRunRepository runRepository;
    private final SimulatedResponderRepository responderRepository;
    private final IncidentRepository incidentRepository;
    private final ObjectMapper objectMapper;

    @Transactional
    public SimulationResponse create(UUID userId, CreateSimulationRequest request) {
        Point target = resolveTarget(request);
        Instant now = Instant.now();

        SimulationRun run = SimulationRun.builder()
            .id(UUID.randomUUID())
            .incidentId(request.incidentId())
            .createdBy(userId)
            .status(SimulationStatus.RUNNING)
            .target(target)
            .respondersCount(orDefault(request.respondersCount(), 5))
            .spawnRadiusMeters(orDefault(request.spawnRadiusMeters(), 3000.0))
            .speedKmh(orDefault(request.speedKmh(), 40.0))
            .timeScale(orDefault(request.timeScale(), 10.0))
            .approachRadiusMeters(orDefault(request.approachRadiusMeters(), 500.0))
            .arrivalRadiusMeters(orDefault(request.arrivalRadiusMeters(), 25.0))
            .simulatedElapsedSeconds(0.0)
            .createdAt(now)
            .lastTickAt(now)
            .build();

        if (run.getApproachRadiusMeters() <= run.getArrivalRadiusMeters()) {
            throw new IllegalArgumentException("approachRadiusMeters must be greater than arrivalRadiusMeters");
        }

        // La requête d'apparition lit la cible dans simulation_runs : la ligne doit exister.
        runRepository.saveAndFlush(run);
        responderRepository.spawnResponders(run.getId(), run.getRespondersCount(), run.getSpeedKmh() / 3.6);

        log.info("Simulation {} started: {} responders around ({}, {})",
            run.getId(), run.getRespondersCount(), target.getY(), target.getX());
        return toResponse(run);
    }

    @Transactional(readOnly = true)
    public SimulationResponse get(UUID id) {
        return toResponse(findRun(id));
    }

    @Transactional(readOnly = true)
    public List<SimulationSummary> listRecent() {
        return runRepository.findTop20ByOrderByCreatedAtDesc().stream()
            .map(run -> new SimulationSummary(
                run.getId(),
                run.getIncidentId(),
                run.getStatus(),
                run.getTarget().getY(),
                run.getTarget().getX(),
                run.getRespondersCount(),
                run.getSimulatedElapsedSeconds(),
                run.getCreatedAt()))
            .toList();
    }

    @Transactional
    public SimulationResponse pause(UUID id) {
        SimulationRun run = findRun(id);
        requireStatus(run, SimulationStatus.RUNNING, "Only a running simulation can be paused");
        run.setStatus(SimulationStatus.PAUSED);
        return toResponse(runRepository.save(run));
    }

    @Transactional
    public SimulationResponse resume(UUID id) {
        SimulationRun run = findRun(id);
        requireStatus(run, SimulationStatus.PAUSED, "Only a paused simulation can be resumed");
        run.setStatus(SimulationStatus.RUNNING);
        run.setLastTickAt(Instant.now()); // le temps passé en pause n'est pas simulé
        return toResponse(runRepository.save(run));
    }

    @Transactional
    public SimulationResponse stop(UUID id) {
        SimulationRun run = findRun(id);
        if (run.getStatus() == SimulationStatus.COMPLETED || run.getStatus() == SimulationStatus.STOPPED) {
            return toResponse(run);
        }
        run.setStatus(SimulationStatus.STOPPED);
        run.setCompletedAt(Instant.now());
        return toResponse(runRepository.save(run));
    }

    @Transactional
    public void delete(UUID id) {
        SimulationRun run = findRun(id);
        responderRepository.deleteBySimulationId(run.getId());
        runRepository.delete(run);
    }

    /**
     * Un pas de simulation : avance les secouristes, détecte l'approche puis l'arrivée,
     * et clôt la simulation quand tout le monde est arrivé.
     */
    @Transactional
    public void tick(UUID id) {
        SimulationRun run = runRepository.findById(id).orElse(null);
        if (run == null || run.getStatus() != SimulationStatus.RUNNING) {
            return;
        }

        Instant now = Instant.now();
        double realSeconds = run.getLastTickAt() == null
            ? 1.0
            : Duration.between(run.getLastTickAt(), now).toMillis() / 1000.0;
        realSeconds = Math.clamp(realSeconds, 0.0, MAX_REAL_STEP_SECONDS);
        if (realSeconds <= 0.0) {
            return;
        }

        double dt = realSeconds * run.getTimeScale();
        double elapsedBefore = run.getSimulatedElapsedSeconds();
        double elapsed = elapsedBefore + dt;

        run.setSimulatedElapsedSeconds(elapsed);
        run.setLastTickAt(now);
        runRepository.saveAndFlush(run);

        responderRepository.advance(run.getId(), dt, elapsedBefore);
        responderRepository.markApproaching(run.getId());
        responderRepository.markArrived(run.getId(), elapsed);

        if (responderRepository.countActive(run.getId()) == 0) {
            run.setStatus(SimulationStatus.COMPLETED);
            run.setCompletedAt(now);
            runRepository.save(run);
            log.info("Simulation {} completed after {} simulated seconds", run.getId(), Math.round(elapsed));
        }
    }

    private Point resolveTarget(CreateSimulationRequest request) {
        if (request.incidentId() != null) {
            Incident incident = incidentRepository.findById(request.incidentId())
                .orElseThrow(() -> new ResourceNotFoundException("Incident not found"));
            return WGS84.createPoint(new Coordinate(incident.getLongitude(), incident.getLatitude()));
        }
        if (request.latitude() == null || request.longitude() == null) {
            throw new IllegalArgumentException("Provide either incidentId or latitude and longitude");
        }
        return WGS84.createPoint(new Coordinate(request.longitude(), request.latitude()));
    }

    private SimulationRun findRun(UUID id) {
        return runRepository.findById(id)
            .orElseThrow(() -> new ResourceNotFoundException("Simulation not found"));
    }

    private static void requireStatus(SimulationRun run, SimulationStatus expected, String message) {
        if (run.getStatus() != expected) {
            throw new InvalidIncidentStateException(message);
        }
    }

    private SimulationResponse toResponse(SimulationRun run) {
        List<SimulatedResponderDto> responders = responderRepository.findViewsBySimulationId(run.getId())
            .stream()
            .map(this::toDto)
            .toList();

        long enRoute = countStatus(responders, SimulatedResponderStatus.EN_ROUTE);
        long approaching = countStatus(responders, SimulatedResponderStatus.APPROACHING);
        long arrived = countStatus(responders, SimulatedResponderStatus.ARRIVED);

        return new SimulationResponse(
            run.getId(),
            run.getIncidentId(),
            run.getStatus(),
            run.getTarget().getY(),
            run.getTarget().getX(),
            run.getRespondersCount(),
            run.getSpawnRadiusMeters(),
            run.getSpeedKmh(),
            run.getTimeScale(),
            run.getApproachRadiusMeters(),
            run.getArrivalRadiusMeters(),
            run.getSimulatedElapsedSeconds(),
            enRoute,
            approaching,
            arrived,
            run.getCreatedAt(),
            run.getCompletedAt(),
            parseGeoJson(runRepository.getApproachPerimeterGeoJson(run.getId())),
            parseGeoJson(runRepository.getSpawnZoneGeoJson(run.getId())),
            responders
        );
    }

    private SimulatedResponderDto toDto(SimulatedResponderView v) {
        boolean arrived = SimulatedResponderStatus.ARRIVED.name().equals(v.getStatus());
        double speedMps = nz(v.getSpeedMps());
        Double eta = arrived || speedMps <= 0 ? null : nz(v.getRemainingMeters()) / speedMps;

        return new SimulatedResponderDto(
            v.getId(),
            v.getLabel(),
            v.getStatus(),
            nz(v.getLatitude()),
            nz(v.getLongitude()),
            v.getHeadingDeg(),
            nz(v.getProgress()),
            speedMps * 3.6,
            nz(v.getRouteLengthMeters()),
            nz(v.getRemainingMeters()),
            nz(v.getDistanceToTargetMeters()),
            nz(v.getTraveledMeters()),
            eta,
            v.getArrivalRank(),
            v.getArrivedAfterSeconds(),
            parseGeoJson(v.getRouteGeoJson()),
            parseGeoJson(v.getTraveledGeoJson())
        );
    }

    private static long countStatus(List<SimulatedResponderDto> responders, SimulatedResponderStatus status) {
        return responders.stream().filter(r -> status.name().equals(r.status())).count();
    }

    private JsonNode parseGeoJson(String geoJson) {
        if (geoJson == null || geoJson.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readTree(geoJson);
        } catch (Exception ex) {
            log.debug("Invalid GeoJSON ignored: {}", ex.getMessage());
            return null;
        }
    }

    private static double nz(Double value) {
        return value == null ? 0.0 : value;
    }

    private static <T> T orDefault(T value, T fallback) {
        return value != null ? value : fallback;
    }
}
