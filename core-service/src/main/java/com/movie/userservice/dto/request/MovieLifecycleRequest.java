package com.movie.userservice.dto.request;

import java.time.LocalDateTime;

public record MovieLifecycleRequest(
        String reason,
        LocalDateTime publishAt,
        LocalDateTime unpublishAt
) {
}
