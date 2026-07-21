package com.movie.userservice.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.time.LocalDateTime;
import java.util.UUID;

public record SearchHistoryResponse(
        UUID id,
        String query,
        @JsonProperty("result_count") Integer resultCount,
        @JsonProperty("created_at") LocalDateTime createdAt
) {
}
