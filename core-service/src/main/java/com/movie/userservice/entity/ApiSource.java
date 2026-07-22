package com.movie.userservice.entity;

import com.movie.userservice.enums.EndpointVersion;
import com.movie.userservice.enums.HealthStatus;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "api_sources")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ApiSource {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false, unique = true, length = 100)
    private String code;

    @Column(nullable = false, length = 255)
    private String name;

    @Column(name = "base_url", nullable = false, length = 255)
    private String baseUrl;

    @Column(nullable = false)
    @Builder.Default
    private boolean enabled = true;

    @Column(name = "sync_enabled", nullable = false)
    @Builder.Default
    private boolean syncEnabled = false;

    @Enumerated(EnumType.STRING)
    @Column(name = "endpoint_version", length = 20)
    @Builder.Default
    private EndpointVersion endpointVersion = EndpointVersion.V3;

    @Column(name = "request_timeout_ms")
    @Builder.Default
    private Integer requestTimeoutMs = 15000;

    @Column(name = "max_retries")
    @Builder.Default
    private Integer maxRetries = 3;

    @Column(name = "retry_delay_ms")
    @Builder.Default
    private Integer retryDelayMs = 2000;

    @Column(name = "rate_limit_per_second")
    @Builder.Default
    private Integer rateLimitPerSecond = 5;

    @Column(name = "cron_expression", length = 100)
    private String cronExpression;

    @Column(name = "schedule_zone_id", length = 80)
    @Builder.Default
    private String scheduleZoneId = "Asia/Ho_Chi_Minh";

    @Column(name = "incremental_page_limit")
    @Builder.Default
    private Integer incrementalPageLimit = 5;

    @Column(name = "default_page_size")
    @Builder.Default
    private Integer defaultPageSize = 20;

    @Column(name = "excluded_category_slugs", columnDefinition = "TEXT")
    private String excludedCategorySlugs; // Comma separated slugs e.g. "phim-18"

    @Enumerated(EnumType.STRING)
    @Column(name = "last_health_status", length = 50)
    private HealthStatus lastHealthStatus;

    @Column(name = "last_health_checked_at")
    private LocalDateTime lastHealthCheckedAt;

    @Column(name = "last_response_time_ms")
    private Long lastResponseTimeMs;

    @Column(name = "last_successful_sync_at")
    private LocalDateTime lastSuccessfulSyncAt;

    @Column(name = "last_failed_sync_at")
    private LocalDateTime lastFailedSyncAt;

    @Column(name = "last_error_message", columnDefinition = "TEXT")
    private String lastErrorMessage;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;
    
    @Column(name = "created_by")
    private String createdBy;
    
    @Column(name = "updated_by")
    private String updatedBy;
}
