package com.movie.userservice.client.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class KkPhimMovieDto {
    @JsonProperty("modified")
    private ModifiedDto modified;
    @JsonProperty("_id")
    private String id;
    private String name;
    private String slug;
    @JsonProperty("origin_name")
    private String originName;
    @JsonProperty("poster_url")
    private String posterUrl;
    @JsonProperty("thumb_url")
    private String thumbUrl;
    private int year;
    
    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class ModifiedDto {
        private String time;
    }
}
