package com.movie.userservice.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.movie.userservice.enums.PlanTier;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SubscriptionPlanResponse {

    private String id;
    private String name;
    private String slug;

    private PlanTier tier;

    @JsonProperty("duration_months")
    private Integer durationMonths;

    private BigDecimal price;

    @JsonProperty("original_price")
    private BigDecimal originalPrice;

    private String currency;
    private String description;

    /** Structured plan features with values (replaces legacy string JSON array). */
    private List<PlanFeatureValueResponse> features;

    /** Convenience labels derived from feature name + value for simple UIs. */
    @JsonProperty("feature_labels")
    private List<String> featureLabels;

    @JsonProperty("is_purchasable")
    private boolean isPurchasable;

    @JsonProperty("display_order")
    private Integer displayOrder;

    @JsonProperty("discount_percent")
    private Integer discountPercent;
}
