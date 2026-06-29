package com.movie.userservice.client.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Data;

import java.util.List;

@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class KkPhimLatestResponse {
    private boolean status;
    private KkPhimPaginationDto pagination;
    private List<KkPhimMovieDto> items;
}
