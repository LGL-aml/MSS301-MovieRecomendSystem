package com.movie.userservice.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.UUID;

public record AdResponse(
        UUID id,
        String name,
        @JsonProperty("ad_type") String adType,
        @JsonProperty("media_url") String mediaUrl,
        @JsonProperty("click_url") String clickUrl,
        @JsonProperty("skip_after_seconds") Integer skipAfterSeconds
) {
}
