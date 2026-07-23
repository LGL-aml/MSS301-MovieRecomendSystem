package com.movie.userservice.enums;

/**
 * OS / platform family of a signed-in client.
 */
public enum DevicePlatform {
    WINDOWS,
    MACOS,
    ANDROID,
    IOS,
    LINUX,
    CHROME_OS,
    SMART_TV,
    UNKNOWN;

    public static DevicePlatform fromHint(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return DevicePlatform.valueOf(value.trim().toUpperCase());
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }
}
