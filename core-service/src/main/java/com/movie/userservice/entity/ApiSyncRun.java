package com.movie.userservice.entity;

import com.movie.userservice.enums.SyncMode;
import com.movie.userservice.enums.SyncStatus;
import com.movie.userservice.enums.TriggerType;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "api_sync_runs")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ApiSyncRun {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "source_id", nullable = false)
    private UUID sourceId;

    @Enumerated(EnumType.STRING)
    @Column(name = "trigger_type", nullable = false, length = 50)
    private TriggerType triggerType;

    @Enumerated(EnumType.STRING)
    @Column(name = "sync_mode", nullable = false, length = 50)
    private SyncMode syncMode;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 50)
    private SyncStatus status;

    @Column(name = "started_at")
    private LocalDateTime startedAt;

    @Column(name = "finished_at")
    private LocalDateTime finishedAt;

    @Column(name = "page_from")
    private Integer pageFrom;

    @Column(name = "page_to")
    private Integer pageTo;

    @Column(name = "current_page")
    private Integer currentPage;

    @Column(name = "total_pages")
    private Integer totalPages;

    @Column(name = "items_received")
    @Builder.Default
    private Integer itemsReceived = 0;

    @Column(name = "items_processed")
    @Builder.Default
    private Integer itemsProcessed = 0;

    @Column(name = "items_created")
    @Builder.Default
    private Integer itemsCreated = 0;

    @Column(name = "items_updated")
    @Builder.Default
    private Integer itemsUpdated = 0;

    @Column(name = "items_unchanged")
    @Builder.Default
    private Integer itemsUnchanged = 0;

    @Column(name = "items_skipped")
    @Builder.Default
    private Integer itemsSkipped = 0;

    @Column(name = "items_failed")
    @Builder.Default
    private Integer itemsFailed = 0;

    @Column(name = "triggered_by")
    private String triggeredBy;

    @Column(name = "error_summary", columnDefinition = "TEXT")
    private String errorSummary;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;
}
