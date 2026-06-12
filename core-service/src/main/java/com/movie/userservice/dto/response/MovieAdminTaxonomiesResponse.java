package com.movie.userservice.dto.response;

import java.util.List;

public record MovieAdminTaxonomiesResponse(
        List<CatalogMovieTaxonomyResponse> categories,
        List<CatalogMovieTaxonomyResponse> countries
) {
}
