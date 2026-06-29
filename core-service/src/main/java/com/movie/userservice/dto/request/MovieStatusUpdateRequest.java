package com.movie.userservice.dto.request;

import lombok.Data;

@Data
public class MovieStatusUpdateRequest {
    private Boolean visible;
    private Boolean featured;
    private Boolean hot;
}
