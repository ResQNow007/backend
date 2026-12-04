package com.resqnow.incident.simulation.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Les tables de simulation sont créées par Hibernate (ddl-auto=update), qui ne crée pas
 * les index spatiaux : on ajoute ici les index GiST utilisés par ST_DWithin.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SimulationSchemaInitializer {

    private final JdbcTemplate jdbcTemplate;

    @EventListener(ApplicationReadyEvent.class)
    public void createSpatialIndexes() {
        try {
            jdbcTemplate.execute("""
                CREATE INDEX IF NOT EXISTS idx_simulation_runs_target_geog
                    ON simulation_runs USING GIST ((target::geography))
                """);
            jdbcTemplate.execute("""
                CREATE INDEX IF NOT EXISTS idx_simulated_responders_position_geog
                    ON simulated_responders USING GIST ((position::geography))
                """);
            jdbcTemplate.execute("""
                CREATE INDEX IF NOT EXISTS idx_simulated_responders_simulation
                    ON simulated_responders (simulation_id, status)
                """);
        } catch (Exception ex) {
            log.warn("Could not create simulation spatial indexes: {}", ex.getMessage());
        }
    }
}
