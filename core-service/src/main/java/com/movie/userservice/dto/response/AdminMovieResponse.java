package com.movie.userservice.dto.response;

import java.time.LocalDateTime;
import java.util.List;

public record AdminMovieResponse(
        String id,
        String slug,
        String name,
        String originName,
        String content,
        String posterUrl,
        String thumbUrl,
        String trailerUrl,
        Integer releaseYear,
        String time,
        String episodeCurrent,
        String episodeTotal,
        String quality,
        String lang,
        String tmdbType,
        Double tmdbVoteAverage,
        Integer tmdbVoteCount,
        Integer popularityScore,
        Integer releaseRank,
        List<CatalogMovieTaxonomyResponse> categories,
        List<CatalogMovieTaxonomyResponse> countries,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
}
