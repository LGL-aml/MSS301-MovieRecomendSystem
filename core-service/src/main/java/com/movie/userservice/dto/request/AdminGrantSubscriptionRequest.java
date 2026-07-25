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

    /**
     * Optional selling-option duration. When {@code days} is absent, grant length =
     * this many months (defaults to 1 when neither is set).
     */
    @Min(1)
    @JsonProperty("duration_months")
    private Integer durationMonths;

    /** Override grant length in days; takes precedence over duration_months. */
    @Min(1)
    private Integer days;
}
