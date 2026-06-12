package com.movie.userservice.service;

import com.movie.userservice.dto.request.UpsertMovieRequest;
import com.movie.userservice.dto.response.AdminMovieResponse;
import com.movie.userservice.dto.response.MovieAdminTaxonomiesResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface MovieAdminService {
    Page<AdminMovieResponse> getMoviesForAdmin(String keyword, Pageable pageable);

    AdminMovieResponse getMovieForAdmin(String slug);

    AdminMovieResponse createMovie(UpsertMovieRequest request);

    AdminMovieResponse updateMovie(String slug, UpsertMovieRequest request);

    void deleteMovie(String slug);

    MovieAdminTaxonomiesResponse getTaxonomies();
}
