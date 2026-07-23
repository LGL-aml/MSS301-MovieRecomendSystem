package com.movie.userservice.search.meili;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.movie.userservice.entity.Movie;
import com.movie.userservice.entity.MovieCategory;
import com.movie.userservice.entity.MovieCountry;
import com.movie.userservice.util.MoviePublicationPolicy;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;

public record MovieSearchDocument(
        String id,
        String slug,
        String title,
        @JsonProperty("local_title") String localTitle,
        @JsonProperty("original_title") String originalTitle,
        String content,
        List<String> actors,
        List<String> directors,
        @JsonProperty("category_slugs") List<String> categorySlugs,
        @JsonProperty("category_names") List<String> categoryNames,
        @JsonProperty("country_slugs") List<String> countrySlugs,
        @JsonProperty("country_names") List<String> countryNames,
        Integer year,
        String language,
        String type,
        String quality,
        @JsonProperty("poster_url") String posterUrl,
        @JsonProperty("popularity_score") int popularityScore,
        @JsonProperty("release_rank") int releaseRank,
        @JsonProperty("updated_at") long updatedAt,
        @JsonProperty("is_visible") boolean visible,
        @JsonProperty("is_publicly_available") boolean publiclyAvailable
) {
    public static MovieSearchDocument from(Movie movie) {
        return new MovieSearchDocument(
                movie.getId().toString(),
                movie.getSlug(),
                movie.getDisplayTitle(),
                movie.getLocalTitle(),
                movie.getOriginName(),
                movie.getDisplayDescription(),
                splitNames(movie.getActor()),
                splitNames(movie.getDirector()),
                movie.getCategories().stream().map(MovieCategory::getSlug).sorted().toList(),
                movie.getCategories().stream().map(MovieCategory::getName).sorted().toList(),
                movie.getCountries().stream().map(MovieCountry::getSlug).sorted().toList(),
                movie.getCountries().stream().map(MovieCountry::getName).sorted().toList(),
                movie.getReleaseYear(),
                movie.getLang(),
                movie.getTmdbType(),
                movie.getQuality(),
                movie.getDisplayPoster(),
                movie.getPopularityScore() == null ? 0 : movie.getPopularityScore(),
                movie.getReleaseRank() == null ? 0 : movie.getReleaseRank(),
                movie.getUpdatedAt() == null ? 0 : movie.getUpdatedAt().toInstant(ZoneOffset.UTC).toEpochMilli(),
                movie.isVisible(),
                MoviePublicationPolicy.isPubliclyAvailable(movie, LocalDateTime.now()));
    }

    private static List<String> splitNames(String value) {
        if (value == null || value.isBlank()) {
            return List.of();
        }
        return Arrays.stream(value.split(","))
                .map(String::trim)
                .filter(part -> !part.isBlank())
                .distinct()
                .toList();
    }
}
