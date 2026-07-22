package com.movie.userservice.dto.request;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.time.LocalDateTime;
import java.util.UUID;

public record EditorialPlacementRequest(
        @NotNull UUID movieId,
        @NotBlank String placementType,
        @NotBlank String placementKey,
        @NotNull @Min(1) Integer position,
        LocalDateTime startAt,
        LocalDateTime endAt,
        String reason
) {
}
