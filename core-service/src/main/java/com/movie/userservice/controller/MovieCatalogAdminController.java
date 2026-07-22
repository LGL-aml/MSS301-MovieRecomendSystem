package com.movie.userservice.controller;

import com.movie.userservice.dto.request.BulkActionRequest;
import com.movie.userservice.dto.request.MovieStatusUpdateRequest;
import com.movie.userservice.dto.response.AdminMovieResponse;
import com.movie.userservice.dto.response.ApiResponse;
import com.movie.userservice.service.MovieAdminService;
import com.movie.userservice.service.MovieCatalogService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/admin/movies")
@RequiredArgsConstructor
@Tag(name = "Movie Catalog Admin", description = "Movie catalog management APIs for admin dashboard")
@PreAuthorize("hasRole('ADMIN')")
public class MovieCatalogAdminController {

    private final MovieAdminService movieAdminService;
    private final MovieCatalogService movieCatalogService;

    @GetMapping("/home-programming")
    @Operation(summary = "Preview the effective editorial + behavioral home hero")
    public ResponseEntity<ApiResponse<com.movie.userservice.dto.response.HomeHeroResponse>> getHomeProgramming(
            @RequestParam(defaultValue = "10") int limit
    ) {
        return ResponseEntity.ok(ApiResponse.success(
                movieCatalogService.getHeroMovies(limit),
                "Success"
        ));
    }

    @GetMapping
    @Operation(summary = "Get movies with server-side filtering")
    public ResponseEntity<ApiResponse<Page<AdminMovieResponse>>> getMovies(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) Boolean visible,
            @RequestParam(required = false) Boolean featured,
            @RequestParam(required = false) Boolean hot,
            @RequestParam(required = false) Integer year,
            Pageable pageable
    ) {
        return ResponseEntity.ok(ApiResponse.success(
                movieAdminService.getMoviesByFilter(keyword, visible, featured, hot, year, pageable),
                "Success"
        ));
    }

    @GetMapping("/{movieId}")
    @Operation(summary = "Get movie detail for admin")
    public ResponseEntity<ApiResponse<AdminMovieResponse>> getMovie(@PathVariable UUID movieId) {
        return ResponseEntity.ok(ApiResponse.success(
                movieAdminService.getMovieById(movieId),
                "Success"
        ));
    }

    @PatchMapping("/{movieId}/visibility")
    @Operation(summary = "Toggle visibility")
    public ResponseEntity<ApiResponse<Void>> updateVisibility(
            @PathVariable UUID movieId,
            @RequestBody MovieStatusUpdateRequest request
    ) {
        movieAdminService.updateVisibility(movieId, request.getVisible());
        return ResponseEntity.ok(ApiResponse.success(null, "Visibility updated successfully"));
    }

    @PatchMapping("/{movieId}/featured")
    @Operation(summary = "Toggle featured")
    public ResponseEntity<ApiResponse<Void>> updateFeatured(
            @PathVariable UUID movieId,
            @RequestBody MovieStatusUpdateRequest request
    ) {
        movieAdminService.updateFeatured(movieId, request.getFeatured());
        return ResponseEntity.ok(ApiResponse.success(null, "Featured updated successfully"));
    }

    @PatchMapping("/{movieId}/hot")
    @Operation(summary = "Toggle hot")
    public ResponseEntity<ApiResponse<Void>> updateHot(
            @PathVariable UUID movieId,
            @RequestBody MovieStatusUpdateRequest request
    ) {
        movieAdminService.updateHot(movieId, request.getHot());
        return ResponseEntity.ok(ApiResponse.success(null, "Hot updated successfully"));
    }

    @PostMapping("/bulk-action")
    @Operation(summary = "Perform bulk action on movies")
    public ResponseEntity<ApiResponse<Void>> bulkAction(@Valid @RequestBody BulkActionRequest request) {
        movieAdminService.bulkAction(request);
        return ResponseEntity.ok(ApiResponse.success(null, "Bulk action executed successfully"));
    }

    @PostMapping("/{movieId}/sync")
    @Operation(summary = "Sync specific movie from KKPhim")
    public ResponseEntity<ApiResponse<Void>> syncMovie(@PathVariable UUID movieId) {
        movieAdminService.syncSingleMovie(movieId);
        return ResponseEntity.ok(ApiResponse.success(null, "Sync started successfully"));
    }

    @PatchMapping("/{movieId}/overrides")
    @Operation(summary = "Update movie admin overrides")
    public ResponseEntity<ApiResponse<AdminMovieResponse>> updateOverrides(
            @PathVariable UUID movieId,
            @RequestBody com.movie.userservice.dto.request.MovieOverridesUpdateRequest overrides
    ) {
        return ResponseEntity.ok(ApiResponse.success(movieAdminService.updateOverrides(movieId, overrides), "Overrides updated"));
    }

    @GetMapping("/{movieId}/episodes")
    @Operation(summary = "Get episodes for a movie")
    public ResponseEntity<ApiResponse<java.util.List<Object>>> getEpisodes(@PathVariable UUID movieId) {
        return ResponseEntity.ok(ApiResponse.success(java.util.List.of(), "Success"));
    }
}
