package com.movie.userservice.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.movie.userservice.enums.FeatureValueType;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PlanFeatureValueResponse {

    private String id;

    private String code;

    private String name;

    private String description;

    @JsonProperty("value_type")
    private FeatureValueType valueType;

    private String value;

    @JsonProperty("display_order")
    private Integer displayOrder;
}
