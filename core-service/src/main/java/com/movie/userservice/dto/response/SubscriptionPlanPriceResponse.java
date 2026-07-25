package com.movie.userservice.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SubscriptionPlanPriceResponse {

    private String id;

    @JsonProperty("duration_months")
    private Integer durationMonths;

    private BigDecimal price;

    @JsonProperty("original_price")
    private BigDecimal originalPrice;

    private String currency;

    @JsonProperty("discount_percent")
    private Integer discountPercent;

    @JsonProperty("is_active")
    private boolean isActive;
}
