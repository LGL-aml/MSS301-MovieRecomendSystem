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
public class AdminPlanResponse {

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

    @JsonProperty("is_active")
    private boolean isActive;

    @JsonProperty("display_order")
    private Integer displayOrder;

    @JsonProperty("discount_percent")
    private Integer discountPercent;

    @JsonProperty("created_at")
    private String createdAt;

    @JsonProperty("updated_at")
    private String updatedAt;
}
