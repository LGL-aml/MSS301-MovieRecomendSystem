package com.movie.userservice.dto.response;

public record CatalogCategoryResponse(
        String id,
        String name,
        String slug,
        long movieCount
) {
}
