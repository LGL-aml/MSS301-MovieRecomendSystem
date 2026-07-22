package com.movie.userservice.dto.request;

import com.movie.userservice.enums.EndpointVersion;
import lombok.Data;

@Data
public class UpdateApiSourceRequest {
    private String name;
    private String baseUrl;
    private Boolean enabled;
    private Boolean syncEnabled;
    private EndpointVersion endpointVersion;
    private Integer requestTimeoutMs;
    private Integer maxRetries;
    private Integer retryDelayMs;
    private Integer rateLimitPerSecond;
    private String cronExpression;
    private String scheduleZoneId;
    private Integer incrementalPageLimit;
    private Integer defaultPageSize;
    private String excludedCategorySlugs;
}
