package com.movie.userservice.client.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

import java.util.List;

@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class KkPhimEpisodeServerDto {
    @JsonProperty("server_name")
    private String serverName;
    @JsonProperty("server_data")
    private List<KkPhimEpisodeDto> serverData;
}
