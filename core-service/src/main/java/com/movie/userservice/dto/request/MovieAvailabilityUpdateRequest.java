package com.movie.userservice.dto.request;

import com.movie.userservice.enums.PremiumType;
import jakarta.validation.constraints.Min;

import java.time.LocalDateTime;

public record MovieAvailabilityUpdateRequest(
        PremiumType premiumType,
        @Min(value = 0, message = "Free episode limit must be >= 0") Integer freeEpisodeLimit,
        LocalDateTime availabilityStartAt,
        LocalDateTime availabilityEndAt,
        String reason
) {
}
