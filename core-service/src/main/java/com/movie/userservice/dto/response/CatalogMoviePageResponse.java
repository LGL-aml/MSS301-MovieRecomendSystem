package com.movie.userservice.dto.response;

import java.util.List;
import java.util.UUID;

public record CatalogMoviePageResponse(
        String title,
        List<CatalogMovieResponse> items,
        CatalogPaginationResponse pagination,
        UUID searchRequestId,
        String rankingSource,
        String searchBackend,
        boolean degraded
) {
    public CatalogMoviePageResponse(
            String title,
            List<CatalogMovieResponse> items,
            CatalogPaginationResponse pagination
    ) {
        this(title, items, pagination, null, "catalog", "postgresql", false);
    }
}
