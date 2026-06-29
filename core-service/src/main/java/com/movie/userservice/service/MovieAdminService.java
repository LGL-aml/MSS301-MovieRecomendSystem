package com.movie.userservice.service;

import com.movie.userservice.dto.request.BulkActionRequest;
import com.movie.userservice.dto.request.UpsertMovieRequest;
import com.movie.userservice.dto.response.AdminMovieResponse;
import com.movie.userservice.dto.response.MovieAdminTaxonomiesResponse;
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

    Page<AdminMovieResponse> getMoviesByFilter(String keyword, Boolean visible, Boolean featured, Boolean hot, Integer year, Pageable pageable);

    AdminMovieResponse getMovieById(UUID movieId);

    void updateVisibility(UUID movieId, Boolean visible);

    void updateFeatured(UUID movieId, Boolean featured);

    void updateHot(UUID movieId, Boolean hot);

    void bulkAction(BulkActionRequest request);

    void syncSingleMovie(UUID movieId);

    AdminMovieResponse updateOverrides(UUID movieId, com.movie.userservice.dto.request.MovieOverridesUpdateRequest request);
}
