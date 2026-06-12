package com.movie.userservice.dto.response;

public record CatalogPaginationResponse(
        long totalItems,
        int totalItemsPerPage,
        int currentPage,
        int totalPages
) {
}
