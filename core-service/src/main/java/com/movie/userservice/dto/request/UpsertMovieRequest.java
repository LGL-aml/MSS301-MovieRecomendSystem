package com.movie.userservice.dto.request;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import jakarta.validation.Valid;

import com.movie.userservice.enums.PremiumType;

import java.util.List;

public record UpsertMovieRequest(
        @NotBlank
        @Size(max = 200)
        String slug,

        @NotBlank
        @Size(max = 255)
        String name,

        @NotBlank
        @Size(max = 255)
        String originName,

        String content,
        String posterUrl,
        String thumbUrl,
        String trailerUrl,

        @NotNull
        @Min(1900)
        @Max(2100)
        Integer releaseYear,

        @Size(max = 100)
        String time,

        @Size(max = 100)
        String episodeCurrent,

        @Size(max = 100)
        String episodeTotal,

        @Size(max = 50)
        String quality,

        @Size(max = 50)
        String lang,

        String actor,
        String director,

        @Size(max = 50)
        String tmdbType,

        Double tmdbVoteAverage,
        Integer tmdbVoteCount,

        @NotNull
        Integer popularityScore,

        @NotNull
        Integer releaseRank,

        @NotEmpty
        List<String> categorySlugs,

        @NotEmpty
        List<String> countrySlugs,

        PremiumType premiumType,

        @Min(0)
        Integer freeEpisodeLimit,

        String relatedMovieSlug,

        @Valid
        List<AdminEpisodeCreateRequest> episodes
) {
}
