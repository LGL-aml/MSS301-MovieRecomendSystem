package com.movie.userservice.dto.request;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

public record AdminEpisodeUpdateRequest(
        Boolean active,
        @Min(value = 0, message = "Sort order must be >= 0") Integer sortOrder,
        @Size(max = 255) String sourceServerName,
        @Size(max = 255) String sourceEpisodeName,
        @Size(max = 255) String episodeSlug,
        @Size(max = 255) String episodeFilename,
        String sourceLink,
        String sourceM3u8Link,
        @Size(max = 50) String mediaProvider,
        @Size(max = 500) String providerPublicId,
        @Min(1) Long providerVersion,
        @Size(max = 100) String providerSignature,
        @Min(1) Integer sourceWidth,
        @Min(1) Integer sourceHeight,
        @Min(0) Double sourceDurationSeconds,
        @Min(1) Long sourceBytes,
        Integer deliveryMaxHeight,
        String reason
) {
}
