package com.movie.userservice.dto.request;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.movie.userservice.enums.PlanTier;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import lombok.Data;

import java.math.BigDecimal;
import java.util.List;

/**
 * Create requires name/slug/tier/duration/price (validated in service).
 * Update is partial: null / omitted fields keep existing values.
 */
@Data
public class AdminPlanUpsertRequest {

    private String name;

    private String slug;

    private PlanTier tier;

    @Min(1)
    @JsonProperty("duration_months")
    private Integer durationMonths;

    @Min(0)
    private BigDecimal price;

    @JsonProperty("original_price")
    private BigDecimal originalPrice;

    private String currency;

    private String description;

    /**
     * When present (including empty list), replaces plan feature assignments.
     * When null on update, existing features are left unchanged.
     */
    @Valid
    private List<PlanFeatureAssignmentRequest> features;

    @JsonProperty("is_purchasable")
    private Boolean isPurchasable;

    @JsonProperty("is_active")
    private Boolean isActive;

    @JsonProperty("display_order")
    private Integer displayOrder;
}
