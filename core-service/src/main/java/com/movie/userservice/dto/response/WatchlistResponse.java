package com.movie.userservice.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.UUID;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class WatchlistResponse {

    private UUID id;

    @JsonProperty("movie_id")
    private UUID movieId;

    private String slug;

    private String name;

    @JsonProperty("origin_name")
    private String originName;

    @JsonProperty("poster_url")
    private String posterUrl;

    @JsonProperty("thumb_url")
    private String thumbUrl;

    private Integer year;

    private String quality;

    @JsonProperty("added_at")
    private LocalDateTime addedAt;

    private String note;
}
