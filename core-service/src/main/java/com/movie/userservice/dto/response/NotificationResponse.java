package com.movie.userservice.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.time.Instant;
import java.util.UUID;

public record NotificationResponse(
        UUID id,
        String type,
        String title,
        String message,
        String link,
        @JsonProperty("is_read") boolean read,
        /** UTC instant (ISO-8601 with {@code Z}) so clients can convert to local time. */
        @JsonProperty("created_at") Instant createdAt
) {
}
