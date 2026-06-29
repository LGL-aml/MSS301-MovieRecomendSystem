package com.movie.userservice.client.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;
import java.util.List;

@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class KkPhimMovieDetailDto {
    private String id;
    private String name;
    private String slug;
    @JsonProperty("origin_name")
    private String originName;
    private String content;
    private String type;
    private String status;
    @JsonProperty("poster_url")
    private String posterUrl;
    @JsonProperty("thumb_url")
    private String thumbUrl;
    @JsonProperty("trailer_url")
    private String trailerUrl;
    private String time;
    @JsonProperty("episode_current")
    private String episodeCurrent;
    @JsonProperty("episode_total")
    private String episodeTotal;
    private String quality;
    private String lang;
    private int year;
    private List<String> actor;
    private List<String> director;
    private List<KkPhimTaxonomyDto> category;
    private List<KkPhimTaxonomyDto> country;
    
    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class TmdbDto {
        private String type;
        private String id;
        @JsonProperty("vote_average")
        private Double voteAverage;
        @JsonProperty("vote_count")
        private Integer voteCount;
    }
    
    @JsonProperty("tmdb")
    private TmdbDto tmdb;
}
