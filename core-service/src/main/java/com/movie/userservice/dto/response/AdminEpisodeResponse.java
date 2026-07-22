package com.movie.userservice.dto.response;

import java.time.LocalDateTime;

public record AdminEpisodeResponse(
        String id,
        String movieId,
        String sourceServerName,
        String sourceEpisodeName,
        String episodeSlug,
        String episodeFilename,
        String sourceLink,
        String sourceM3u8Link,
        String mediaProvider,
        String providerPublicId,
        Long providerVersion,
        Integer sourceWidth,
        Integer sourceHeight,
        Double sourceDurationSeconds,
        Long sourceBytes,
        Integer deliveryMaxHeight,
        Integer sortOrder,
        boolean active,
        boolean playable,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
}
