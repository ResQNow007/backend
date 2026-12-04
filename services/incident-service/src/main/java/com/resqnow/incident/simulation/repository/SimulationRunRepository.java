package com.resqnow.incident.simulation.repository;

import com.resqnow.incident.simulation.entity.SimulationRun;
import com.resqnow.incident.simulation.enums.SimulationStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface SimulationRunRepository extends JpaRepository<SimulationRun, UUID> {

    List<SimulationRun> findTop20ByOrderByCreatedAtDesc();

    @Query("select r.id from SimulationRun r where r.status = :status")
    List<UUID> findIdsByStatus(@Param("status") SimulationStatus status);

    /** Périmètre d'approche : disque géodésique autour de la cible (ST_Buffer sur geography). */
    @Query(value = """
        SELECT ST_AsGeoJSON(ST_Buffer(r.target::geography, r.approach_radius_m)::geometry)
        FROM simulation_runs r
        WHERE r.id = :id
        """, nativeQuery = true)
    String getApproachPerimeterGeoJson(@Param("id") UUID id);

    /**
     * Zone d'apparition des secouristes : couronne entre 35 % et 100 % du rayon,
     * obtenue par différence de deux buffers (ST_Difference).
     */
    @Query(value = """
        SELECT ST_AsGeoJSON(ST_Difference(
            ST_Buffer(r.target::geography, r.spawn_radius_m)::geometry,
            ST_Buffer(r.target::geography, r.spawn_radius_m * 0.35)::geometry
        ))
        FROM simulation_runs r
        WHERE r.id = :id
        """, nativeQuery = true)
    String getSpawnZoneGeoJson(@Param("id") UUID id);
}
