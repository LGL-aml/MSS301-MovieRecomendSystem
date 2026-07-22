package com.movie.userservice.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

public record DeviceListResponse(
        List<UserDeviceResponse> devices,
        @JsonProperty("recent_sessions") List<UserDeviceResponse> recentSessions,
        @JsonProperty("max_devices") int maxDevices,
        @JsonProperty("active_count") long activeCount,
        @JsonProperty("plan_tier") String planTier
) {
}
