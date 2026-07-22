package com.movie.userservice.controller;

import com.movie.userservice.dto.response.ApiResponse;
import com.movie.userservice.dto.response.CatalogMovieListResponse;
import com.movie.userservice.dto.response.CatalogMoviePageResponse;
import com.movie.userservice.dto.response.MovieSearchSuggestionResponse;
import com.movie.userservice.dto.response.CatalogMovieResponse;
import com.movie.userservice.dto.response.CatalogMovieTaxonomyResponse;
import com.movie.userservice.dto.response.HomeHeroResponse;
import com.movie.userservice.service.MovieCatalogService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/movies")
@RequiredArgsConstructor
@Tag(name = "Movie Catalog", description = "Movie listing APIs for frontend catalog screens")
public class MovieCatalogController {

    private final MovieCatalogService movieCatalogService;

    @GetMapping
    @Operation(summary = "Get all movies")
    public ResponseEntity<ApiResponse<CatalogMoviePageResponse>> getAllMovies(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "24") int limit
    ) {
        return ResponseEntity.ok(ApiResponse.success(
                movieCatalogService.getAllMovies(page, limit),
                "Success"
        ));
    }

    @GetMapping("/latest")
    @Operation(summary = "Get latest movies")
    public ResponseEntity<ApiResponse<CatalogMoviePageResponse>> getLatestMovies(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int limit
    ) {
        return ResponseEntity.ok(ApiResponse.success(
                movieCatalogService.getLatestMovies(page, limit),
                "Success"
        ));
    }

    @GetMapping("/hero")
    @Operation(summary = "Get editorially ranked movies for the home hero")
    public ResponseEntity<ApiResponse<HomeHeroResponse>> getHeroMovies(
            @RequestParam(defaultValue = "6") int limit
    ) {
        return ResponseEntity.ok(ApiResponse.success(
                movieCatalogService.getHeroMovies(limit),
                "Success"
        ));
    }

    @GetMapping("/trending")
    @Operation(summary = "Get trending movies")
    public ResponseEntity<ApiResponse<CatalogMovieListResponse>> getTrendingMovies(
            @RequestParam(defaultValue = "10") int limit
    ) {
        return ResponseEntity.ok(ApiResponse.success(
                movieCatalogService.getTrendingMovies(limit),
                "Success"
        ));
    }

    @GetMapping("/countries/{countrySlug}")
    @Operation(summary = "Get movies by country")
    public ResponseEntity<ApiResponse<CatalogMovieListResponse>> getMoviesByCountry(
            @PathVariable String countrySlug,
            @RequestParam(defaultValue = "10") int limit
    ) {
        return ResponseEntity.ok(ApiResponse.success(
                movieCatalogService.getMoviesByCountry(countrySlug, limit),
                "Success"
        ));
    }

    @GetMapping("/categories/{categorySlug}")
    @Operation(summary = "Get movies by category")
    public ResponseEntity<ApiResponse<CatalogMoviePageResponse>> getMoviesByCategory(
            @PathVariable String categorySlug,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "24") int limit
    ) {
        return ResponseEntity.ok(ApiResponse.success(
                movieCatalogService.getMoviesByCategory(categorySlug, page, limit),
                "Success"
        ));
    }

    @GetMapping("/countries")
    @Operation(summary = "Get all countries for catalog navigation")
    public ResponseEntity<ApiResponse<List<CatalogMovieTaxonomyResponse>>> getCountries() {
        return ResponseEntity.ok(ApiResponse.success(
                movieCatalogService.getCountries(),
                "Success"
        ));
    }

    @GetMapping("/search")
    @Operation(summary = "Search movies by keyword and filters")
    public ResponseEntity<ApiResponse<CatalogMoviePageResponse>> searchMovies(
            @RequestParam(defaultValue = "") String keyword,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String country,
            @RequestParam(required = false) Integer year,
            @RequestParam(required = false) String lang,
            @RequestParam(required = false) String type,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "24") int limit,
            @RequestParam(defaultValue = "relevance") String sortField,
            @RequestParam(defaultValue = "desc") String sortType,
            @RequestParam(required = false) String sessionId
    ) {
        return ResponseEntity.ok(ApiResponse.success(
                movieCatalogService.searchMovies(keyword, category, country, year, lang, type, page, limit,
                        sortField, sortType, sessionId),
                "Success"
        ));
    }

    @GetMapping("/search/suggestions")
    @Operation(summary = "Type-ahead movie suggestions ranked by relevance")
    public ResponseEntity<ApiResponse<List<MovieSearchSuggestionResponse>>> searchSuggestions(
            @RequestParam(name = "q") String query,
            @RequestParam(defaultValue = "8") int limit
    ) {
        return ResponseEntity.ok(ApiResponse.success(
                movieCatalogService.searchSuggestions(query, limit),
                "Success"
        ));
    }

    @GetMapping("/{slug}/related")
    @Operation(summary = "Get related movies by slug")
    public ResponseEntity<ApiResponse<CatalogMovieListResponse>> getRelatedMovies(
            @PathVariable String slug,
            @RequestParam(defaultValue = "6") int limit
    ) {
        return ResponseEntity.ok(ApiResponse.success(
                movieCatalogService.getRelatedMovies(slug, limit),
                "Success"
        ));
    }

    @GetMapping("/{slug}")
    @Operation(summary = "Get movie detail by slug")
    public ResponseEntity<ApiResponse<CatalogMovieResponse>> getMovieDetail(@PathVariable String slug) {
        return ResponseEntity.ok(ApiResponse.success(
                movieCatalogService.getMovieDetail(slug),
                "Success"
        ));
    }
}
