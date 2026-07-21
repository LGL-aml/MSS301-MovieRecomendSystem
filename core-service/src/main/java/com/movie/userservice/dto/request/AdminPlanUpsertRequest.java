package com.movie.userservice.dto.request;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

@Data
public class AdminPlanUpsertRequest {

    @NotBlank
    private String name;

    @NotBlank
    private String slug;

    @NotNull
    @Min(1)
    @JsonProperty("duration_months")
    private Integer durationMonths;

    @NotNull
    @Min(0)
    private BigDecimal price;

    @JsonProperty("original_price")
    private BigDecimal originalPrice;

    private String currency = "VND";

    private String description;

    private List<String> features;

    @JsonProperty("is_active")
    private Boolean isActive = true;

    @JsonProperty("display_order")
    private Integer displayOrder = 0;
}
