package com.resqnow.auth.enums;

public enum PlatformType {
    ANDROID,
    IOS,
    WEB;

    public static PlatformType fromString(String value) {
        if (value == null || value.isBlank()) {
            return WEB;
        }
        try {
            return PlatformType.valueOf(value.toUpperCase());
        } catch (IllegalArgumentException e) {
            return WEB;
        }
    }
}
