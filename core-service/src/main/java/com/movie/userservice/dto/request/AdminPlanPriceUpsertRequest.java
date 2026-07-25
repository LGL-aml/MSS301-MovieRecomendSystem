package com.movie.userservice.dto.request;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.Min;
import lombok.Data;

import java.math.BigDecimal;

/**
 * Upsert a selling option under a subscription plan.
 * Create requires duration_months + price; update is partial when id is set.
 */
@Data
public class AdminPlanPriceUpsertRequest {

    /** Existing price id for update; null = create new row. */
    private String id;

    @Min(1)
    @JsonProperty("duration_months")
    private Integer durationMonths;

    @Min(0)
    private BigDecimal price;

    @JsonProperty("original_price")
    private BigDecimal originalPrice;

    @JsonProperty("discount_percent")
    private Integer discountPercent;

    private String currency;

    @JsonProperty("is_active")
    private Boolean isActive;
}
