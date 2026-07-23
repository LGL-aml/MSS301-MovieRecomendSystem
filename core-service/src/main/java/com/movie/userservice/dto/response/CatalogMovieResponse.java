package com.movie.userservice.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;
import java.util.UUID;

public record CatalogMovieResponse(
        UUID id,
        String slug,
        String name,
        @JsonProperty("origin_name") String originName,
        String content,
        @JsonProperty("poster_url") String posterUrl,
        @JsonProperty("thumb_url") String thumbUrl,
        @JsonProperty("trailer_url") String trailerUrl,
        Integer year,
        @JsonProperty("episode_current") String episodeCurrent,
        @JsonProperty("episode_total") String episodeTotal,
        String quality,
        String lang,
        String time,
        List<CatalogMovieTaxonomyResponse> category,
        List<CatalogMovieTaxonomyResponse> country,
        List<String> actor,
        List<String> director,
        CatalogMovieTmdbResponse tmdb,
        @JsonProperty("m3u8Url") String m3u8Url,
        List<CatalogServerResponse> episodes,
        @JsonProperty("premium_type") String premiumType,
        @JsonProperty("free_episode_limit") Integer freeEpisodeLimit,
        @JsonProperty("requires_subscription") boolean requiresSubscription,
        @JsonProperty("user_has_access") Boolean userHasAccess,
        @JsonProperty("related_movie_slug") String relatedMovieSlug
) {
}
