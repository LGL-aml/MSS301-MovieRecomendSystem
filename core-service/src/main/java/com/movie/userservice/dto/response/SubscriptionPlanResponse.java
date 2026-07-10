package com.movie.userservice.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;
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

    @JsonProperty("duration_months")
    private Integer durationMonths;

    private BigDecimal price;

    @JsonProperty("original_price")
    private BigDecimal originalPrice;

    private String currency;
    private String description;
    private List<String> features;

    @JsonProperty("display_order")
    private Integer displayOrder;

    /** Discount percentage calculated from original_price vs price */
    @JsonProperty("discount_percent")
    private Integer discountPercent;
}
