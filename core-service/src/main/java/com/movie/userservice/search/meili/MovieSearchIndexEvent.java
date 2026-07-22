package com.movie.userservice.search.meili;

import java.time.Instant;
import java.util.UUID;

public record MovieSearchIndexEvent(
        UUID eventId,
        UUID movieId,
        String operation,
        Instant occurredAt
) {
}
