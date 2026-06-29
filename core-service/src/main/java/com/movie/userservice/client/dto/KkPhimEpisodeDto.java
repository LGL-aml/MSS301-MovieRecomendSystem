package com.movie.userservice.client.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class KkPhimEpisodeDto {
    private String name;
    private String slug;
    private String filename;
    @JsonProperty("link_embed")
    private String linkEmbed;
    @JsonProperty("link_m3u8")
    private String linkM3u8;
}
