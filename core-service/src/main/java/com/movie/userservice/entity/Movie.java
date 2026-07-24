package com.movie.userservice.entity;

import com.movie.userservice.enums.PremiumType;
import com.movie.userservice.enums.ContentLifecycleStatus;
import com.movie.userservice.enums.MovieSyncStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;

@Entity
@Table(name = "movies")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Movie {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false, unique = true, length = 200)
    private String slug;

    @Column(nullable = false, length = 255)
    private String name;

    @Column(name = "origin_name", nullable = false, length = 255)
    private String originName;

    @Column(columnDefinition = "TEXT")
    private String content;

    @Column(name = "poster_url", columnDefinition = "TEXT")
    private String posterUrl;

    @Column(name = "thumb_url", columnDefinition = "TEXT")
    private String thumbUrl;

    @Column(name = "trailer_url", columnDefinition = "TEXT")
    private String trailerUrl;

    @Column(name = "release_year")
    private Integer releaseYear;

    @Column(name = "movie_time", length = 100)
    private String time;

    @Column(name = "episode_current", length = 100)
    private String episodeCurrent;

    @Column(name = "episode_total", length = 100)
    private String episodeTotal;

    @Column(length = 50)
    private String quality;

    @Column(length = 50)
    private String lang;

    @Column(name = "actor", columnDefinition = "TEXT")
    private String actor;

    @Column(name = "director", columnDefinition = "TEXT")
    private String director;

    @Column(name = "tmdb_type", length = 50)
    private String tmdbType;

    @Column(name = "tmdb_vote_average")
    private Double tmdbVoteAverage;

    @Column(name = "tmdb_vote_count")
    private Integer tmdbVoteCount;

    @Column(name = "popularity_score", nullable = false)
    private Integer popularityScore;

    @Column(name = "release_rank", nullable = false)
    private Integer releaseRank;

    @ManyToMany(fetch = FetchType.LAZY)
    @JoinTable(
            name = "movie_category_map",
            joinColumns = @JoinColumn(name = "movie_id"),
            inverseJoinColumns = @JoinColumn(name = "category_id")
    )
    @Builder.Default
    private Set<MovieCategory> categories = new LinkedHashSet<>();

    @ManyToMany(fetch = FetchType.LAZY)
    @JoinTable(
            name = "movie_country_map",
            joinColumns = @JoinColumn(name = "movie_id"),
            inverseJoinColumns = @JoinColumn(name = "country_id")
    )
    @Builder.Default
    private Set<MovieCountry> countries = new LinkedHashSet<>();

    /**
     * Plans that may unlock this movie (N-N). Empty = fall back to {@link #premiumType} rules.
     * Example: Vietnamese cinema linked only to PREMIUM plans so VIP cannot watch.
     */
    @ManyToMany(fetch = FetchType.LAZY)
    @JoinTable(
            name = "movie_subscription_plans",
            joinColumns = @JoinColumn(name = "movie_id"),
            inverseJoinColumns = @JoinColumn(name = "plan_id")
    )
    @Builder.Default
    private Set<SubscriptionPlan> allowedPlans = new LinkedHashSet<>();

    @Column(name = "is_visible", nullable = false, columnDefinition = "boolean default true")
    @Builder.Default
    private boolean isVisible = true;

    @Column(name = "is_featured", nullable = false, columnDefinition = "boolean default false")
    @Builder.Default
    private boolean isFeatured = false;

    @Column(name = "is_hot", nullable = false, columnDefinition = "boolean default false")
    @Builder.Default
    private boolean isHot = false;

    @Column(name = "display_order", nullable = false, columnDefinition = "integer default 0")
    @Builder.Default
    private Integer displayOrder = 0;

    @Column(name = "local_title", length = 255)
    private String localTitle;

    @Column(name = "local_description", columnDefinition = "TEXT")
    private String localDescription;

    @Column(name = "manual_poster_url", columnDefinition = "TEXT")
    private String manualPosterUrl;

    @Column(name = "seo_title", length = 255)
    private String seoTitle;

    @Column(name = "seo_description", columnDefinition = "TEXT")
    private String seoDescription;

    @Column(name = "admin_note", columnDefinition = "TEXT")
    private String adminNote;

    @Column(name = "admin_status_override", length = 50)
    private String adminStatusOverride;

    /**
     * Content access gating level. If null, auto-detected:
     * single movies → PREMIUM, series → FREEMIUM.
     * Admin can explicitly override this.
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "premium_type", length = 20)
    private PremiumType premiumType;

    /**
     * Number of episodes accessible without subscription (for FREEMIUM movies).
     * Default is 2. Only meaningful when effective premium type is FREEMIUM.
     */
    @Column(name = "free_episode_limit", columnDefinition = "integer default 2")
    @Builder.Default
    private Integer freeEpisodeLimit = 2;

    @Enumerated(EnumType.STRING)
    @Column(name = "lifecycle_status", length = 30)
    private ContentLifecycleStatus lifecycleStatus;

    @Column(name = "availability_start_at")
    private LocalDateTime availabilityStartAt;

    @Column(name = "availability_end_at")
    private LocalDateTime availabilityEndAt;

    @Column(name = "last_published_at")
    private LocalDateTime lastPublishedAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "sync_status", length = 30)
    private MovieSyncStatus syncStatus;

    @Column(name = "last_sync_at")
    private LocalDateTime lastSyncAt;

    @Column(name = "last_sync_error", length = 1000)
    private String lastSyncError;

    @Column(name = "source_modified_at")
    private LocalDateTime sourceModifiedAt;

    @Column(name = "tmdb_id", length = 100)
    private String tmdbId;

    @Column(name = "external_id", length = 100)
    private String externalId;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    @Column(name = "related_movie_slug", length = 200)
    private String relatedMovieSlug;

    // Helper methods for display
    public String getDisplayTitle() {
        return (localTitle != null && !localTitle.isBlank()) ? localTitle : name;
    }

    public String getDisplayDescription() {
        return (localDescription != null && !localDescription.isBlank()) ? localDescription : content;
    }

    public String getDisplayPoster() {
        return (manualPosterUrl != null && !manualPosterUrl.isBlank()) ? manualPosterUrl : posterUrl;
    }
}
