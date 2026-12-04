package com.resqnow.incident.simulation.repository;

import java.util.UUID;

/** Projection d'un secouriste simulé, calculée en SQL (coordonnées, longueurs, GeoJSON). */
public interface SimulatedResponderView {
    UUID getId();
    String getLabel();
    String getStatus();
    Double getLatitude();
    Double getLongitude();
    Double getHeadingDeg();
    Double getProgress();
    Double getSpeedMps();
    Double getRouteLengthMeters();
    Double getRemainingMeters();
    Double getDistanceToTargetMeters();
    Double getTraveledMeters();
    Integer getArrivalRank();
    Double getArrivedAfterSeconds();
    String getRouteGeoJson();
    String getTraveledGeoJson();
}
