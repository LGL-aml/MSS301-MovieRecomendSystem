package com.movie.userservice.dto.request;

import com.movie.userservice.enums.AdType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record AdCampaignRequest(
        @NotBlank String name,
        @NotNull AdType adType,
        @NotBlank String mediaUrl,
        String clickUrl,
        Integer weight,
        Integer skipAfterSeconds
) {
}
