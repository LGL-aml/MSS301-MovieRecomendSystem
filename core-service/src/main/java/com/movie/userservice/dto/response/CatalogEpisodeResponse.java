package com.movie.userservice.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.UUID;

public record CatalogEpisodeResponse(
        UUID id,
        String name,
        String slug,
        @JsonProperty("stream_url") String streamUrl,
        @JsonProperty("is_locked") boolean locked
) {
}
