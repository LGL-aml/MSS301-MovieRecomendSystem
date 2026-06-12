package com.movie.userservice.dto.response;

import java.util.List;

public record CatalogMovieListResponse(
        String title,
        List<CatalogMovieResponse> items
) {
}
