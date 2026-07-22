package com.movie.userservice.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;

public record AdminDeviceActionResponse(
        @JsonProperty("revoked_count") long revokedCount,
        @JsonProperty("identity_sync_succeeded") boolean identitySyncSucceeded
) {
}
