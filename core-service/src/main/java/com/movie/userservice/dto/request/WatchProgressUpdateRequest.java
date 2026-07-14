package com.movie.userservice.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

public record WatchProgressUpdateRequest(
        @NotBlank @Size(max = 255) String episodeSlug,
        @PositiveOrZero double currentSeconds,
        @Positive double durationSeconds,
        @Size(max = 255) String sessionId
) {
}
