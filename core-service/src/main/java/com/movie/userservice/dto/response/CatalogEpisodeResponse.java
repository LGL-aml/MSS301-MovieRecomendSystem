package com.movie.userservice.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;

public record CatalogEpisodeResponse(
        String name,
        String slug,
        @JsonProperty("stream_url") String streamUrl,
        @JsonProperty("is_locked") boolean locked
) {
}

