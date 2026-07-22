package com.movie.userservice.dto.request;

import jakarta.validation.constraints.Min;

public record AdminEpisodeUpdateRequest(
        Boolean active,
        @Min(value = 0, message = "Sort order must be >= 0") Integer sortOrder,
        String reason
) {
}
