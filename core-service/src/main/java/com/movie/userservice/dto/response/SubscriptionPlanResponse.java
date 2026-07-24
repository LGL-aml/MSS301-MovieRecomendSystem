package com.movie.userservice.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.movie.userservice.enums.PlanTier;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SubscriptionPlanResponse {

    private String id;
    private String name;

    /** Product code (e.g. vip, premium). Kept as {@code slug} for existing clients. */
    private String slug;

    @JsonProperty("code")
    public String getCode() {
        return slug;
    }

    private PlanTier tier;

    private String description;

    /** Structured plan features with values — single source of truth per product. */
    private List<PlanFeatureValueResponse> features;

    /** Convenience labels derived from feature name + value for simple UIs. */
    @JsonProperty("feature_labels")
    private List<String> featureLabels;

    /** Selling options (1 / 6 / 12 months, etc.). */
    private List<SubscriptionPlanPriceResponse> prices;

    @JsonProperty("is_purchasable")
    private boolean isPurchasable;

    @JsonProperty("display_order")
    private Integer displayOrder;
}
