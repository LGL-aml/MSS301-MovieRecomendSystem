package com.movie.userservice.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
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

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;
}
