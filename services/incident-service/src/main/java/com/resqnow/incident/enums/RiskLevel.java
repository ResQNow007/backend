package com.resqnow.incident.enums;

public enum RiskLevel {
    LOW(1),
    MEDIUM(2),
    HIGH(3),
    CRITICAL(4);

    private final int severityOrder;

    RiskLevel(int severityOrder) {
        this.severityOrder = severityOrder;
    }

    public int severityOrder() {
        return severityOrder;
    }
}
