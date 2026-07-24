package com.movie.userservice.dto.request;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class PlanFeatureAssignmentRequest {

    /** Prefer stable code when assigning features to a plan. */
    @JsonProperty("feature_code")
    private String featureCode;

    @JsonProperty("feature_id")
    private String featureId;

    @NotBlank
    private String value;
}
