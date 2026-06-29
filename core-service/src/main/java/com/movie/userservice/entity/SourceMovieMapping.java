package com.movie.userservice.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(
    name = "source_movie_mappings",
    uniqueConstraints = {
        @UniqueConstraint(columnNames = {"source_id", "external_id"}),
        @UniqueConstraint(columnNames = {"source_id", "source_slug"})
    }
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class SourceMovieMapping {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "source_id", nullable = false)
    private UUID sourceId;

    @Column(name = "movie_id", nullable = false)
    private UUID movieId;

    @Column(name = "external_id", length = 100)
    private String externalId;

    @Column(name = "source_slug", length = 200, nullable = false)
    private String sourceSlug;

    @Column(name = "source_modified_at")
    private LocalDateTime sourceModifiedAt;

    @Column(name = "payload_hash", length = 255)
    private String payloadHash;

    @Column(name = "last_synced_at")
    private LocalDateTime lastSyncedAt;

    @Column(name = "raw_metadata", columnDefinition = "TEXT")
    private String rawMetadata;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;
}
