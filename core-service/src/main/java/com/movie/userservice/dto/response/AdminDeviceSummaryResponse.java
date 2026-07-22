package com.movie.userservice.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.UUID;

public record AdminDeviceSummaryResponse(
        @JsonProperty("account_id") UUID accountId,
        @JsonProperty("active_count") long activeCount,
        @JsonProperty("max_devices") int maxDevices,
        @JsonProperty("plan_tier") String planTier
) {
}
