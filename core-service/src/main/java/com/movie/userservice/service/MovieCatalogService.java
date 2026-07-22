package com.movie.userservice.service;

import com.movie.userservice.dto.response.CatalogCategoryResponse;
import com.movie.userservice.dto.response.CatalogMovieListResponse;
import com.movie.userservice.dto.response.CatalogMoviePageResponse;
import com.movie.userservice.dto.response.CatalogMovieResponse;
import com.movie.userservice.dto.response.CatalogMovieTaxonomyResponse;
import com.movie.userservice.dto.response.MovieSearchSuggestionResponse;
import com.movie.userservice.dto.response.HomeHeroResponse;

import java.util.List;

public interface MovieCatalogService {
    CatalogMoviePageResponse getAllMovies(int page, int limit);

    CatalogMoviePageResponse getLatestMovies(int page, int limit);
    HomeHeroResponse getHeroMovies(int limit);
    CatalogMovieListResponse getTrendingMovies(int limit);
    CatalogMovieListResponse getMoviesByCountry(String countrySlug, int limit);
    CatalogMoviePageResponse getMoviesByCategory(String categorySlug, int page, int limit);
    CatalogMoviePageResponse searchMovies(String keyword, String category, String country, Integer year, String lang,
                                          String type, int page, int limit, String sortField, String sortType,
                                          String sessionId);
    List<MovieSearchSuggestionResponse> searchSuggestions(String query, int limit);
    CatalogMovieResponse getMovieDetail(String slug);
    CatalogMovieListResponse getRelatedMovies(String slug, int limit);
    List<CatalogCategoryResponse> getCategories();
    List<CatalogMovieTaxonomyResponse> getCountries();
}
