package com.movie.userservice.dto.request;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.util.UUID;

@Data
public class AdminGrantSubscriptionRequest {

    /** Prefer account UUID when known. */
    @JsonProperty("user_id")
    private UUID userId;

    /** Resolve user by email when user_id is absent. */
    private String email;

    @NotNull
    @JsonProperty("plan_id")
    private UUID planId;

    /** Override plan duration; defaults to plan.durationMonths * 30 days approx via months. */
    @Min(1)
    private Integer days;
}
