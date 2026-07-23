package com.movie.userservice.enums;

/**
 * Coarse device form-factor used for display and auditing.
 * Quota enforcement remains a flat concurrent-login count by plan tier.
 */
public enum DeviceType {
    MOBILE,
    TABLET,
    LAPTOP,
    TV,
    UNKNOWN;

    public static DeviceType fromHint(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return DeviceType.valueOf(value.trim().toUpperCase());
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }
}
