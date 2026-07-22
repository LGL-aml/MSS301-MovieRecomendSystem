package com.movie.userservice.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "episodes")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Episode {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "movie_id", nullable = false)
    private UUID movieId;

    @Column(name = "source_server_name", length = 255)
    private String sourceServerName;

    @Column(name = "source_episode_name", length = 255)
    private String sourceEpisodeName;

    @Column(name = "episode_slug", length = 255)
    private String episodeSlug;

    @Column(name = "episode_filename", length = 255)
    private String episodeFilename;

    @Column(name = "source_link", columnDefinition = "TEXT")
    private String sourceLink;
    
    @Column(name = "source_m3u8_link", columnDefinition = "TEXT")
    private String sourceM3u8Link;

    @Column(name = "media_provider", length = 50)
    private String mediaProvider;

    @Column(name = "provider_public_id", length = 500)
    private String providerPublicId;

    @Column(name = "provider_version")
    private Long providerVersion;

    @Column(name = "source_width")
    private Integer sourceWidth;

    @Column(name = "source_height")
    private Integer sourceHeight;

    @Column(name = "source_duration_seconds")
    private Double sourceDurationSeconds;

    @Column(name = "source_bytes")
    private Long sourceBytes;

    @Column(name = "delivery_max_height")
    private Integer deliveryMaxHeight;

    @Column(name = "sort_order")
    private Integer sortOrder;

    @Column(name = "is_active", nullable = false)
    @Builder.Default
    private boolean isActive = true;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;
}
