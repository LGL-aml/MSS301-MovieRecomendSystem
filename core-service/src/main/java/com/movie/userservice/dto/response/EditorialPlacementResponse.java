package com.movie.userservice.dto.response;

import java.time.LocalDateTime;

public record EditorialPlacementResponse(
        String id,
        String movieId,
        String movieTitle,
        String posterUrl,
        String placementType,
        String placementKey,
        Integer position,
        LocalDateTime startAt,
        LocalDateTime endAt,
        boolean enabled,
        LocalDateTime updatedAt
) {
}
