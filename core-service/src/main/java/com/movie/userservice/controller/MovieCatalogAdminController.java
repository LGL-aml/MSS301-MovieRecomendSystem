package com.movie.userservice.controller;

import com.movie.userservice.dto.request.BulkActionRequest;
import com.movie.userservice.dto.request.MovieStatusUpdateRequest;
import com.movie.userservice.dto.request.AdminEpisodeUpdateRequest;
import com.movie.userservice.dto.request.MovieAvailabilityUpdateRequest;
import com.movie.userservice.dto.request.MovieLifecycleRequest;
import com.movie.userservice.dto.request.AdminEpisodeCreateRequest;
import com.movie.userservice.dto.request.UpsertMovieRequest;
import com.movie.userservice.dto.response.AdminEpisodeResponse;
import com.movie.userservice.dto.response.AdminMovieResponse;
import com.movie.userservice.dto.response.ApiResponse;
import com.movie.userservice.dto.response.AuditLogResponse;
import com.movie.userservice.dto.response.MovieReadinessResponse;
import com.movie.userservice.entity.AuditLog;
import com.movie.userservice.enums.ContentLifecycleStatus;
import com.movie.userservice.enums.MovieSyncStatus;
import com.movie.userservice.repository.AuditLogRepository;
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
import java.util.List;

@RestController
@RequestMapping("/api/admin/movies")
@RequiredArgsConstructor
@Tag(name = "Movie Catalog Admin", description = "Movie catalog management APIs for admin dashboard")
@PreAuthorize("hasRole('ADMIN')")
public class MovieCatalogAdminController {

    private final MovieAdminService movieAdminService;
    private final MovieCatalogService movieCatalogService;
    private final AuditLogRepository auditLogRepository;

    @PostMapping
    @Operation(summary = "Create a draft movie with optional episodes")
    public ResponseEntity<ApiResponse<AdminMovieResponse>> createMovie(
            @Valid @RequestBody UpsertMovieRequest request
    ) {
        return ResponseEntity.ok(ApiResponse.success(movieAdminService.createMovie(request), "Movie created"));
    }

    @GetMapping("/taxonomies")
    @Operation(summary = "Get categories and countries for movie forms")
    public ResponseEntity<ApiResponse<com.movie.userservice.dto.response.MovieAdminTaxonomiesResponse>> getTaxonomies() {
        return ResponseEntity.ok(ApiResponse.success(movieAdminService.getTaxonomies(), "Success"));
    }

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
            @RequestParam(required = false) ContentLifecycleStatus lifecycleStatus,
            @RequestParam(required = false) MovieSyncStatus syncStatus,
            @RequestParam(required = false, defaultValue = "false") Boolean includeArchived,
            Pageable pageable
    ) {
        return ResponseEntity.ok(ApiResponse.success(
                movieAdminService.getMoviesByFilter(keyword, visible, featured, hot, year, lifecycleStatus, syncStatus, includeArchived, pageable),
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

    @PatchMapping("/{movieId}/overrides")
    @Operation(summary = "Update movie admin overrides")
    public ResponseEntity<ApiResponse<AdminMovieResponse>> updateOverrides(
            @PathVariable UUID movieId,
            @RequestBody com.movie.userservice.dto.request.MovieOverridesUpdateRequest overrides
    ) {
        return ResponseEntity.ok(ApiResponse.success(movieAdminService.updateOverrides(movieId, overrides), "Overrides updated"));
    }

    @PutMapping("/{movieId}")
    @Operation(summary = "Update full movie metadata (admin-created movies)")
    public ResponseEntity<ApiResponse<AdminMovieResponse>> updateMovieFull(
            @PathVariable UUID movieId,
            @Valid @RequestBody UpsertMovieRequest request) {
        return ResponseEntity.ok(ApiResponse.success(
                movieAdminService.updateMovieById(movieId, request), "Movie updated"));
    }

    @GetMapping("/{movieId}/episodes")
    @Operation(summary = "Get episodes for a movie")
    public ResponseEntity<ApiResponse<List<AdminEpisodeResponse>>> getEpisodes(@PathVariable UUID movieId) {
        return ResponseEntity.ok(ApiResponse.success(movieAdminService.getEpisodes(movieId), "Success"));
    }

    @PostMapping("/{movieId}/episodes")
    @Operation(summary = "Add an episode to a movie")
    public ResponseEntity<ApiResponse<AdminEpisodeResponse>> createEpisode(
            @PathVariable UUID movieId,
            @Valid @RequestBody AdminEpisodeCreateRequest request
    ) {
        return ResponseEntity.ok(ApiResponse.success(
                movieAdminService.createEpisode(movieId, request), "Episode created"));
    }

    @PatchMapping("/{movieId}/episodes/{episodeId}")
    @Operation(summary = "Update episode operational state")
    public ResponseEntity<ApiResponse<AdminEpisodeResponse>> updateEpisode(
            @PathVariable UUID movieId,
            @PathVariable UUID episodeId,
            @Valid @RequestBody AdminEpisodeUpdateRequest request
    ) {
        return ResponseEntity.ok(ApiResponse.success(
                movieAdminService.updateEpisode(movieId, episodeId, request), "Episode updated"));
    }

    @GetMapping("/{movieId}/episodes/{episodeId}/preview-url")
    @Operation(summary = "Get a signed preview URL for admin video review")
    public ResponseEntity<ApiResponse<java.util.Map<String, String>>> getEpisodePreviewUrl(
            @PathVariable UUID movieId,
            @PathVariable UUID episodeId) {
        return ResponseEntity.ok(ApiResponse.success(
                movieAdminService.getEpisodePreviewUrl(movieId, episodeId), "Success"));
    }

    @GetMapping("/{movieId}/readiness")
    @Operation(summary = "Validate whether a movie is ready to publish")
    public ResponseEntity<ApiResponse<MovieReadinessResponse>> getReadiness(@PathVariable UUID movieId) {
        return ResponseEntity.ok(ApiResponse.success(movieAdminService.getReadiness(movieId), "Success"));
    }

    @PutMapping("/{movieId}/availability")
    @Operation(summary = "Update entitlement and availability window")
    public ResponseEntity<ApiResponse<AdminMovieResponse>> updateAvailability(
            @PathVariable UUID movieId,
            @Valid @RequestBody MovieAvailabilityUpdateRequest request
    ) {
        return ResponseEntity.ok(ApiResponse.success(
                movieAdminService.updateAvailability(movieId, request), "Availability updated"));
    }

    @PostMapping("/{movieId}/publish")
    public ResponseEntity<ApiResponse<AdminMovieResponse>> publish(
            @PathVariable UUID movieId,
            @RequestBody(required = false) MovieLifecycleRequest request
    ) {
        return lifecycle(movieId, ContentLifecycleStatus.PUBLISHED, request, "Movie published");
    }

    @PostMapping("/{movieId}/schedule")
    public ResponseEntity<ApiResponse<AdminMovieResponse>> schedule(
            @PathVariable UUID movieId,
            @RequestBody MovieLifecycleRequest request
    ) {
        return lifecycle(movieId, ContentLifecycleStatus.SCHEDULED, request, "Movie scheduled");
    }

    @PostMapping("/{movieId}/unpublish")
    public ResponseEntity<ApiResponse<AdminMovieResponse>> unpublish(
            @PathVariable UUID movieId,
            @RequestBody MovieLifecycleRequest request
    ) {
        return lifecycle(movieId, ContentLifecycleStatus.UNPUBLISHED, request, "Movie unpublished");
    }

    @PostMapping("/{movieId}/archive")
    public ResponseEntity<ApiResponse<AdminMovieResponse>> archive(
            @PathVariable UUID movieId,
            @RequestBody MovieLifecycleRequest request
    ) {
        return lifecycle(movieId, ContentLifecycleStatus.ARCHIVED, request, "Movie archived");
    }

    @GetMapping("/{movieId}/audit")
    public ResponseEntity<ApiResponse<Page<AuditLogResponse>>> getAudit(@PathVariable UUID movieId, Pageable pageable) {
        Page<AuditLogResponse> result = auditLogRepository
                .findByEntityTypeAndEntityIdOrderByCreatedAtDesc("MOVIE", movieId.toString(), pageable)
                .map(this::toAuditResponse);
        return ResponseEntity.ok(ApiResponse.success(result, "Success"));
    }

    private ResponseEntity<ApiResponse<AdminMovieResponse>> lifecycle(
            UUID movieId, ContentLifecycleStatus target, MovieLifecycleRequest request, String message
    ) {
        return ResponseEntity.ok(ApiResponse.success(
                movieAdminService.transitionLifecycle(movieId, target, request), message));
    }

    private AuditLogResponse toAuditResponse(AuditLog auditLog) {
        return new AuditLogResponse(auditLog.getId(), auditLog.getActorAccountId(), auditLog.getAction(),
                auditLog.getEntityType(), auditLog.getEntityId(), auditLog.getDetail(), auditLog.getCreatedAt());
    }
}
