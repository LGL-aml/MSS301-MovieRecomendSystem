package com.movie.userservice.service;

import com.movie.userservice.dto.request.BulkActionRequest;
import com.movie.userservice.dto.request.UpsertMovieRequest;
import com.movie.userservice.dto.request.AdminEpisodeCreateRequest;
import com.movie.userservice.dto.response.AdminMovieResponse;
import com.movie.userservice.dto.response.AdminEpisodeResponse;
import com.movie.userservice.dto.response.MovieReadinessResponse;
import com.movie.userservice.dto.request.AdminEpisodeUpdateRequest;
import com.movie.userservice.dto.request.MovieAvailabilityUpdateRequest;
import com.movie.userservice.dto.request.MovieLifecycleRequest;
import com.movie.userservice.dto.response.MovieAdminTaxonomiesResponse;
import com.movie.userservice.enums.ContentLifecycleStatus;
import com.movie.userservice.enums.MovieSyncStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.UUID;

public interface MovieAdminService {
    Page<AdminMovieResponse> getMoviesForAdmin(String keyword, Pageable pageable);

    AdminMovieResponse getMovieForAdmin(String slug);

    AdminMovieResponse createMovie(UpsertMovieRequest request);

    AdminMovieResponse updateMovie(String slug, UpsertMovieRequest request);

    void deleteMovie(String slug);

    MovieAdminTaxonomiesResponse getTaxonomies();

    Page<AdminMovieResponse> getMoviesByFilter(String keyword, Boolean visible, Boolean featured, Boolean hot,
                                               Integer year, ContentLifecycleStatus lifecycleStatus,
                                               MovieSyncStatus syncStatus, Boolean includeArchived, Pageable pageable);

    AdminMovieResponse getMovieById(UUID movieId);
    
    java.util.Map<String, String> getEpisodePreviewUrl(UUID movieId, UUID episodeId);
    
    AdminMovieResponse updateMovieById(UUID movieId, UpsertMovieRequest request);

    void updateVisibility(UUID movieId, Boolean visible);

    void updateFeatured(UUID movieId, Boolean featured);

    void updateHot(UUID movieId, Boolean hot);

    void bulkAction(BulkActionRequest request);

    AdminMovieResponse updateOverrides(UUID movieId, com.movie.userservice.dto.request.MovieOverridesUpdateRequest request);

    MovieReadinessResponse getReadiness(UUID movieId);

    java.util.List<AdminEpisodeResponse> getEpisodes(UUID movieId);

    AdminEpisodeResponse updateEpisode(UUID movieId, UUID episodeId, AdminEpisodeUpdateRequest request);

    AdminEpisodeResponse createEpisode(UUID movieId, AdminEpisodeCreateRequest request);

    AdminMovieResponse updateAvailability(UUID movieId, MovieAvailabilityUpdateRequest request);

    AdminMovieResponse transitionLifecycle(UUID movieId, ContentLifecycleStatus target, MovieLifecycleRequest request);
}
