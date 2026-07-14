package com.movie.userservice.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "watch_progress",
        uniqueConstraints = @UniqueConstraint(columnNames = {"account_id", "movie_id", "episode_slug"}))
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class WatchProgress {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "account_id", nullable = false)
    private UUID accountId;

    @Column(name = "movie_id", nullable = false)
    private UUID movieId;

    @Column(name = "episode_slug", nullable = false, length = 255)
    private String episodeSlug;

    @Column(name = "current_seconds", nullable = false)
    private double currentSeconds;

    @Column(name = "duration_seconds", nullable = false)
    private double durationSeconds;

    @Column(name = "completed", nullable = false)
    private boolean completed;

    @Column(name = "progress_event_emitted", nullable = false)
    private boolean progressEventEmitted;

    @Column(name = "complete_event_emitted", nullable = false)
    private boolean completeEventEmitted;

    @Column(name = "session_id", length = 255)
    private String sessionId;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;
}
