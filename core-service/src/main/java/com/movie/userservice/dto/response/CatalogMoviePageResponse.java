package com.movie.userservice.dto.response;

import java.util.List;

public record CatalogMoviePageResponse(
        String title,
        List<CatalogMovieResponse> items,
        CatalogPaginationResponse pagination
) {
}
