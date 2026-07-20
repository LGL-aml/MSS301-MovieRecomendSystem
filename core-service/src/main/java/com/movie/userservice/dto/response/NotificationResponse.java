package com.movie.userservice.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.time.LocalDateTime;
import java.util.UUID;

public record NotificationResponse(
        UUID id,
        String type,
        String title,
        String message,
        String link,
        @JsonProperty("is_read") boolean read,
        @JsonProperty("created_at") LocalDateTime createdAt
) {
}
