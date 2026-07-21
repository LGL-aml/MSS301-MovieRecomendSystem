package com.movie.userservice.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.UUID;

public record MovieSearchSuggestionResponse(
        UUID id,
        String slug,
        String name,
        @JsonProperty("origin_name") String originName,
        @JsonProperty("poster_url") String posterUrl,
        Integer year,
        String quality
) {
}
