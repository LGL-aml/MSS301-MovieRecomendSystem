package com.movie.userservice.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.time.LocalDateTime;
import java.util.UUID;

public record AuditLogResponse(
        UUID id,
        @JsonProperty("actor_account_id") UUID actorAccountId,
        String action,
        @JsonProperty("entity_type") String entityType,
        @JsonProperty("entity_id") String entityId,
        String detail,
        @JsonProperty("created_at") LocalDateTime createdAt
) {
}
