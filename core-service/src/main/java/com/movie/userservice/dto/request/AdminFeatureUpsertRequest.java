package com.movie.userservice.dto.request;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.movie.userservice.enums.FeatureValueType;
import lombok.Data;

/**
 * Create requires code + name (validated in service).
 * Update is partial: null fields keep existing values.
 */
@Data
public class AdminFeatureUpsertRequest {

    private String code;

    private String name;

    private String description;

    @JsonProperty("value_type")
    private FeatureValueType valueType;

    @JsonProperty("display_order")
    private Integer displayOrder;

    @JsonProperty("is_active")
    private Boolean isActive;
}
