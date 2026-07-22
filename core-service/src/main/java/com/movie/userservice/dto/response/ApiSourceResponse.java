package com.movie.userservice.dto.response;

import com.movie.userservice.enums.EndpointVersion;
import com.movie.userservice.enums.HealthStatus;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.UUID;

@Data
public class ApiSourceResponse {
    private UUID id;
    private String code;
    private String name;
    private String baseUrl;
    private boolean enabled;
    private boolean syncEnabled;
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
    private HealthStatus lastHealthStatus;
    private LocalDateTime lastHealthCheckedAt;
    private Long lastResponseTimeMs;
    private LocalDateTime lastSuccessfulSyncAt;
    private LocalDateTime lastFailedSyncAt;
    private String lastErrorMessage;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
