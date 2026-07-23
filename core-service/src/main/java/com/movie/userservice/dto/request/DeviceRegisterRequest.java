package com.movie.userservice.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Register / replace payload. {@code deviceType}, {@code platform}, and {@code browser}
 * are optional Client Hints from the FE; the server re-classifies from User-Agent
 * and only uses hints when UA classification is UNKNOWN.
 */
public record DeviceRegisterRequest(
        @NotBlank @Size(max = 64) String deviceId,
        @Size(max = 200) String deviceName,
        @Size(max = 32) String deviceType,
        @Size(max = 32) String platform,
        @Size(max = 64) String browser
) {
    /** Backward-compatible constructor used by tests and older clients. */
    public DeviceRegisterRequest(String deviceId, String deviceName) {
        this(deviceId, deviceName, null, null, null);
    }
}
