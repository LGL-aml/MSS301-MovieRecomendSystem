package com.movie.userservice.client.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Data;
import java.util.List;

@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class KkPhimCategoryResponse {
    private boolean status;
    private String msg;
    private List<KkPhimTaxonomyDto> data;
}
