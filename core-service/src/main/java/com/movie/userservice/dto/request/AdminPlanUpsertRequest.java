package com.movie.userservice.dto.request;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.movie.userservice.enums.PlanTier;
import jakarta.validation.Valid;
import lombok.Data;

import java.util.List;

/**
 * Create requires name/slug/tier (validated in service).
 * Update is partial: null / omitted fields keep existing values.
 * Pricing belongs on {@link #prices}, not on the plan product.
 */
@Data
public class AdminPlanUpsertRequest {

    private String name;

    private String slug;

    private PlanTier tier;

    private String description;

    /**
     * When present (including empty list), replaces plan feature assignments.
     * When null on update, existing features are left unchanged.
     */
    @Valid
    private List<PlanFeatureAssignmentRequest> features;

    /**
     * When present (including empty list), syncs selling options.
     * When null on update, existing prices are left unchanged.
     */
    @Valid
    private List<AdminPlanPriceUpsertRequest> prices;

    @JsonProperty("is_purchasable")
    private Boolean isPurchasable;

    @JsonProperty("is_active")
    private Boolean isActive;

    @JsonProperty("display_order")
    private Integer displayOrder;
}
