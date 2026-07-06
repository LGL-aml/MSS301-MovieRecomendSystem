package com.movie.userservice.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

public record CatalogServerResponse(
        @JsonProperty("server_name") String serverName,
        List<CatalogEpisodeResponse> items
) {
}
