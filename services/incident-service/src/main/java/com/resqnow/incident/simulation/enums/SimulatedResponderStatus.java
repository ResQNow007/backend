package com.resqnow.incident.simulation.enums;

/**
 * Cycle de vie d'un secouriste simulé :
 * EN_ROUTE (en déplacement) -> APPROACHING (dans le périmètre, ST_DWithin) -> ARRIVED (sur place).
 */
public enum SimulatedResponderStatus {
    EN_ROUTE,
    APPROACHING,
    ARRIVED
}
