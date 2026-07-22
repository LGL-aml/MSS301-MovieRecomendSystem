package com.movie.userservice.dto.response;

import com.movie.userservice.entity.ApiSyncRun;
import lombok.Builder;
import lombok.Value;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;

@Value
@Builder
public class ApiSourceOperationsResponse {
    ApiSourceResponse source;
    String operationalStatus;
    List<String> statusReasons;
    int windowHours;
    long totalRuns;
    long successfulRuns;
    long partialRuns;
    long failedRuns;
    double successRate;
    long itemsReceived;
    long itemsProcessed;
    long itemsCreated;
    long itemsUpdated;
    long itemsFailed;
    double throughputPerMinute;
    long unresolvedErrors;
    Long dataLagMinutes;
    OffsetDateTime nextScheduledAt;
    boolean autoSyncReady;
    List<String> autoSyncBlockers;
    int consecutiveFailures;
    Instant backoffUntil;
    ApiSyncRun activeRun;
    ApiSyncRun latestRun;
}
