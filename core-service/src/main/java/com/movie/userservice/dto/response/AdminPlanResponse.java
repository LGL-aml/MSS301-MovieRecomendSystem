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
public class AdminPlanResponse {

    private String id;
    private String name;
    private String slug;

    @JsonProperty("code")
    public String getCode() {
        return slug;
    }

    private PlanTier tier;

    private String description;

    private List<PlanFeatureValueResponse> features;

    @JsonProperty("feature_labels")
    private List<String> featureLabels;

    private List<SubscriptionPlanPriceResponse> prices;

    @JsonProperty("is_purchasable")
    private boolean isPurchasable;

    @JsonProperty("is_active")
    private boolean isActive;

    @JsonProperty("display_order")
    private Integer displayOrder;

    @JsonProperty("created_at")
    private String createdAt;

    @JsonProperty("updated_at")
    private String updatedAt;
}
