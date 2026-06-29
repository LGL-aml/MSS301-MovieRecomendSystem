package com.movie.userservice.dto.request;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MovieOverridesUpdateRequest {
    private String localTitle;
    private String localDescription;
    private String manualPosterUrl;
    private String seoTitle;
    private String seoDescription;
    private String adminNote;
    private String adminStatusOverride;
    private Integer displayOrder;
}
