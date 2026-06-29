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
        Boolean isVisible,
        Boolean isFeatured,
        Boolean isHot,
        Integer displayOrder,
        String localTitle,
        String localDescription,
        String manualPosterUrl,
        String seoTitle,
        String seoDescription,
        String adminNote,
        String adminStatusOverride,
        LocalDateTime sourceModifiedAt,
        String tmdbId,
        String externalId,
        List<CatalogMovieTaxonomyResponse> categories,
        List<CatalogMovieTaxonomyResponse> countries,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
}
