package com.movie.userservice.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.movie.userservice.enums.DevicePlatform;
import com.movie.userservice.enums.DeviceType;

import java.time.LocalDateTime;
import java.util.UUID;

public record UserDeviceResponse(
        UUID id,
        @JsonProperty("device_id") String deviceId,
        @JsonProperty("device_name") String deviceName,
        @JsonProperty("device_type") DeviceType deviceType,
        DevicePlatform platform,
        String browser,
        @JsonProperty("user_agent") String userAgent,
        @JsonProperty("ip_address") String ipAddress,
        @JsonProperty("is_current") boolean current,
        boolean revoked,
        @JsonProperty("revoked_at") LocalDateTime revokedAt,
        @JsonProperty("last_active_at") LocalDateTime lastActiveAt,
        @JsonProperty("created_at") LocalDateTime createdAt
) {
}
