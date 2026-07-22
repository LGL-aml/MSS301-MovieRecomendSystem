package com.movie.userservice.entity;

import com.movie.userservice.enums.SyncItemOutcome;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(
        name = "api_sync_item_results",
        indexes = {
                @Index(name = "idx_sync_item_result_run_created", columnList = "sync_run_id,created_at"),
                @Index(name = "idx_sync_item_result_source", columnList = "source_id")
        }
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ApiSyncItemResult {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "sync_run_id", nullable = false)
    private UUID syncRunId;

    @Column(name = "source_id", nullable = false)
    private UUID sourceId;

    @Column(name = "movie_id", nullable = false)
    private UUID movieId;

    @Column(name = "external_id", length = 100)
    private String externalId;

    @Column(name = "movie_slug", nullable = false, length = 200)
    private String movieSlug;

    @Column(name = "movie_name", length = 500)
    private String movieName;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private SyncItemOutcome outcome;

    @Column(name = "page_number")
    private Integer pageNumber;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;
}
