package com.resqnow.incident.simulation.repository;

import com.resqnow.incident.simulation.entity.SimulatedResponder;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

/**
 * Toute la logique de déplacement est exprimée en SQL spatial (PostGIS).
 * Les calculs de distance se font en geography (mètres, sphéroïde WGS84).
 */
public interface SimulatedResponderRepository extends JpaRepository<SimulatedResponder, UUID> {

    /**
     * Fait apparaître N secouristes autour de la cible et calcule leur itinéraire.
     *
     * 1. Zone d'apparition : couronne ST_Difference(ST_Buffer(R), ST_Buffer(0.35 R)),
     *    pour qu'aucun secouriste n'apparaisse collé à l'incident.
     * 2. Points aléatoires dans cette couronne : ST_GeneratePoints + ST_Dump.
     * 3. Point de passage : milieu du segment départ -> cible (ST_LineInterpolatePoint),
     *    décalé perpendiculairement (ST_Project + ST_Azimuth) pour simuler un détour routier.
     * 4. Itinéraire : ST_MakeLine(départ, passage, cible) ; longueur réelle : ST_Length(geography).
     * 5. Numérotation par proximité avec l'opérateur KNN (<->).
     */
    @Modifying
    @Query(value = """
        INSERT INTO simulated_responders (
            id, simulation_id, label, status, speed_mps,
            start_point, route, position, traveled_path,
            progress, route_length_m, remaining_m, distance_to_target_m, heading_deg
        )
        WITH run AS (
            SELECT target, spawn_radius_m
            FROM simulation_runs
            WHERE id = :simulationId
        ),
        spawn_zone AS (
            SELECT target,
                   ST_Difference(
                       ST_Buffer(target::geography, spawn_radius_m)::geometry,
                       ST_Buffer(target::geography, spawn_radius_m * 0.35)::geometry
                   ) AS zone
            FROM run
        ),
        spawn AS (
            SELECT target, (ST_Dump(ST_GeneratePoints(zone, :count))).geom AS start_point
            FROM spawn_zone
        ),
        routed AS (
            SELECT target, start_point,
                   ST_Project(
                       ST_LineInterpolatePoint(ST_MakeLine(start_point, target)::geography, 0.5),
                       ST_Distance(start_point::geography, target::geography) * (0.05 + random() * 0.20),
                       ST_Azimuth(start_point::geography, target::geography)
                           + CASE WHEN random() < 0.5 THEN pi() / 2 ELSE -pi() / 2 END
                   )::geometry AS waypoint
            FROM spawn
        ),
        planned AS (
            SELECT target, start_point, waypoint,
                   ST_MakeLine(ARRAY[start_point, waypoint, target]) AS route
            FROM routed
        )
        SELECT gen_random_uuid(),
               :simulationId,
               'Secouriste ' || row_number() OVER (ORDER BY start_point::geography <-> target::geography),
               'EN_ROUTE',
               :speedMps * (0.8 + random() * 0.4),
               start_point,
               route,
               start_point,
               ST_MakeLine(start_point, start_point),
               0.0,
               ST_Length(route::geography),
               ST_Length(route::geography),
               ST_Distance(start_point::geography, target::geography),
               degrees(ST_Azimuth(start_point::geography, waypoint::geography))
        FROM planned
        """, nativeQuery = true)
    int spawnResponders(
        @Param("simulationId") UUID simulationId,
        @Param("count") int count,
        @Param("speedMps") double speedMps
    );

    /**
     * Fait avancer chaque secouriste en route de (vitesse x dt) mètres sur son itinéraire.
     *
     * - Nouvelle fraction : progress + distance / longueur, bornée à 1.
     * - Nouvelle position : ST_LineInterpolatePoint(route::geography, fraction).
     * - Trace parcourue : ST_AddPoint.
     * - Cap : ST_Azimuth entre l'ancienne et la nouvelle position.
     * - Distance à vol d'oiseau restante : ST_Distance (geography).
     * - Instant exact d'arrivée calculé au sein du pas (r.progress = valeur avant le pas),
     *   pour classer correctement plusieurs arrivées survenues pendant le même pas.
     *
     * NB : pas d'apostrophe dans les commentaires SQL ci-dessous (Spring Data la lirait
     * comme le début d'une chaîne).
     */
    @Modifying
    @Query(value = """
        WITH step AS (
            SELECT r.id,
                   r.position AS old_position,
                   LEAST(1.0, r.progress + (r.speed_mps * :dt) / GREATEST(r.route_length_m, 1.0)) AS new_progress
            FROM simulated_responders r
            WHERE r.simulation_id = :simulationId
              AND r.status IN ('EN_ROUTE', 'APPROACHING')
        ),
        moved AS (
            SELECT s.id, s.old_position, s.new_progress,
                   ST_LineInterpolatePoint(r.route::geography, s.new_progress)::geometry AS new_position
            FROM step s
            JOIN simulated_responders r ON r.id = s.id
        )
        UPDATE simulated_responders r
        SET progress = m.new_progress,
            position = m.new_position,
            traveled_path = ST_AddPoint(r.traveled_path, m.new_position),
            heading_deg = CASE
                WHEN ST_Equals(m.old_position, m.new_position) THEN r.heading_deg
                ELSE degrees(ST_Azimuth(m.old_position::geography, m.new_position::geography))
            END,
            remaining_m = r.route_length_m * (1.0 - m.new_progress),
            distance_to_target_m = ST_Distance(m.new_position::geography, run.target::geography),
            arrived_after_s = CASE
                WHEN m.new_progress >= 1.0 AND r.arrived_after_s IS NULL
                    THEN :elapsedBefore + (r.route_length_m * (1.0 - r.progress)) / NULLIF(r.speed_mps, 0)
                ELSE r.arrived_after_s
            END
        FROM moved m, simulation_runs run
        WHERE r.id = m.id
          AND run.id = :simulationId
        """, nativeQuery = true)
    int advance(
        @Param("simulationId") UUID simulationId,
        @Param("dt") double dtSeconds,
        @Param("elapsedBefore") double elapsedBeforeSeconds
    );

    /** Entrée dans le périmètre d'approche : ST_DWithin (utilise l'index GiST). */
    @Modifying
    @Query(value = """
        UPDATE simulated_responders r
        SET status = 'APPROACHING'
        FROM simulation_runs run
        WHERE run.id = :simulationId
          AND r.simulation_id = run.id
          AND r.status = 'EN_ROUTE'
          AND ST_DWithin(r.position::geography, run.target::geography, run.approach_radius_m)
        """, nativeQuery = true)
    int markApproaching(@Param("simulationId") UUID simulationId);

    /**
     * Arrivée sur place : fin de l'itinéraire ou distance à la cible inférieure au rayon d'arrivée
     * (ST_DWithin). Le rang d'arrivée suit l'ordre des arrivées, les ex aequo étant départagés
     * par la distance restante.
     */
    @Modifying
    @Query(value = """
        WITH arrivals AS (
            SELECT r.id,
                   row_number() OVER (ORDER BY COALESCE(r.arrived_after_s, :elapsed), r.remaining_m, r.id) AS rn
            FROM simulated_responders r
            JOIN simulation_runs run ON run.id = r.simulation_id
            WHERE r.simulation_id = :simulationId
              AND r.status IN ('EN_ROUTE', 'APPROACHING')
              AND (r.progress >= 1.0
                   OR ST_DWithin(r.position::geography, run.target::geography, run.arrival_radius_m))
        ),
        already AS (
            SELECT count(*) AS n
            FROM simulated_responders
            WHERE simulation_id = :simulationId
              AND status = 'ARRIVED'
        )
        UPDATE simulated_responders r
        SET status = 'ARRIVED',
            arrival_rank = a.rn + already.n,
            arrived_after_s = COALESCE(r.arrived_after_s, :elapsed),
            arrived_at = now()
        FROM arrivals a, already
        WHERE r.id = a.id
        """, nativeQuery = true)
    int markArrived(@Param("simulationId") UUID simulationId, @Param("elapsed") double elapsedSeconds);

    @Query(value = """
        SELECT count(*)
        FROM simulated_responders
        WHERE simulation_id = :simulationId
          AND status IN ('EN_ROUTE', 'APPROACHING')
        """, nativeQuery = true)
    long countActive(@Param("simulationId") UUID simulationId);

    @Query(value = """
        SELECT r.id                                   AS "id",
               r.label                                AS "label",
               r.status                               AS "status",
               ST_Y(r.position)                       AS "latitude",
               ST_X(r.position)                       AS "longitude",
               r.heading_deg                          AS "headingDeg",
               r.progress                             AS "progress",
               r.speed_mps                            AS "speedMps",
               r.route_length_m                       AS "routeLengthMeters",
               r.remaining_m                          AS "remainingMeters",
               r.distance_to_target_m                 AS "distanceToTargetMeters",
               ST_Length(r.traveled_path::geography)  AS "traveledMeters",
               r.arrival_rank                         AS "arrivalRank",
               r.arrived_after_s                      AS "arrivedAfterSeconds",
               ST_AsGeoJSON(r.route, 6)               AS "routeGeoJson",
               ST_AsGeoJSON(r.traveled_path, 6)       AS "traveledGeoJson"
        FROM simulated_responders r
        WHERE r.simulation_id = :simulationId
        ORDER BY r.arrival_rank NULLS LAST, r.remaining_m / NULLIF(r.speed_mps, 0)
        """, nativeQuery = true)
    List<SimulatedResponderView> findViewsBySimulationId(@Param("simulationId") UUID simulationId);

    @Modifying
    @Query(value = "DELETE FROM simulated_responders WHERE simulation_id = :simulationId", nativeQuery = true)
    int deleteBySimulationId(@Param("simulationId") UUID simulationId);
}
