package com.movie.userservice.service.impl;

import com.movie.userservice.dto.request.UpsertMovieRequest;
import com.movie.userservice.dto.response.AdminMovieResponse;
import com.movie.userservice.dto.response.CatalogMovieTaxonomyResponse;
import com.movie.userservice.dto.response.MovieAdminTaxonomiesResponse;
import com.movie.userservice.entity.Movie;
import com.movie.userservice.entity.MovieCategory;
import com.movie.userservice.entity.MovieCountry;
import com.movie.userservice.exception.AppException;
import com.movie.userservice.exception.ErrorCode;
import com.movie.userservice.repository.MovieCategoryRepository;
import com.movie.userservice.repository.MovieCountryRepository;
import com.movie.userservice.repository.MovieRepository;
import com.movie.userservice.service.MovieAdminService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class MovieAdminServiceImpl implements MovieAdminService {

    private final MovieRepository movieRepository;
    private final MovieCategoryRepository movieCategoryRepository;
    private final MovieCountryRepository movieCountryRepository;

    @Override
    public Page<AdminMovieResponse> getMoviesForAdmin(String keyword, Pageable pageable) {
        String normalizedKeyword = keyword == null ? "" : keyword.trim();
        Pageable sortedPageable = PageRequest.of(
                pageable.getPageNumber(),
                pageable.getPageSize(),
                Sort.by(Sort.Order.desc("releaseRank"), Sort.Order.desc("updatedAt"))
        );

        return movieRepository.searchAdminMovies(normalizedKeyword, sortedPageable)
                .map(this::toAdminResponse);
    }

    @Override
    public AdminMovieResponse getMovieForAdmin(String slug) {
        return movieRepository.findBySlug(slug)
                .map(this::toAdminResponse)
                .orElseThrow(() -> new AppException(ErrorCode.CATALOG_NOT_FOUND));
    }

    @Override
    @Transactional
    public AdminMovieResponse createMovie(UpsertMovieRequest request) {
        String normalizedSlug = normalizeSlug(request.slug());
        if (movieRepository.existsBySlug(normalizedSlug)) {
            throw new IllegalArgumentException("Movie slug already exists");
        }

        Movie movie = new Movie();
        applyRequest(movie, request, normalizedSlug);
        return toAdminResponse(movieRepository.save(movie));
    }

    @Override
    @Transactional
    public AdminMovieResponse updateMovie(String slug, UpsertMovieRequest request) {
        Movie movie = movieRepository.findBySlug(slug)
                .orElseThrow(() -> new AppException(ErrorCode.CATALOG_NOT_FOUND));

        String normalizedSlug = normalizeSlug(request.slug());
        if (!movie.getSlug().equals(normalizedSlug) && movieRepository.existsBySlug(normalizedSlug)) {
            throw new IllegalArgumentException("Movie slug already exists");
        }

        applyRequest(movie, request, normalizedSlug);
        return toAdminResponse(movieRepository.save(movie));
    }

    @Override
    @Transactional
    public void deleteMovie(String slug) {
        Movie movie = movieRepository.findBySlug(slug)
                .orElseThrow(() -> new AppException(ErrorCode.CATALOG_NOT_FOUND));
        movieRepository.delete(movie);
    }

    @Override
    public MovieAdminTaxonomiesResponse getTaxonomies() {
        List<CatalogMovieTaxonomyResponse> categories = movieCategoryRepository.findAllByOrderByNameAsc().stream()
                .map(this::toTaxonomyResponse)
                .toList();

        List<CatalogMovieTaxonomyResponse> countries = movieCountryRepository.findAllByOrderByNameAsc().stream()
                .map(this::toTaxonomyResponse)
                .toList();

        return new MovieAdminTaxonomiesResponse(categories, countries);
    }

    private void applyRequest(Movie movie, UpsertMovieRequest request, String normalizedSlug) {
        movie.setSlug(normalizedSlug);
        movie.setName(request.name().trim());
        movie.setOriginName(request.originName().trim());
        movie.setContent(normalizeNullable(request.content()));
        movie.setPosterUrl(normalizeNullable(request.posterUrl()));
        movie.setThumbUrl(normalizeNullable(request.thumbUrl()));
        movie.setTrailerUrl(normalizeNullable(request.trailerUrl()));
        movie.setReleaseYear(request.releaseYear());
        movie.setTime(normalizeNullable(request.time()));
        movie.setEpisodeCurrent(normalizeNullable(request.episodeCurrent()));
        movie.setEpisodeTotal(normalizeNullable(request.episodeTotal()));
        movie.setQuality(normalizeNullable(request.quality()));
        movie.setLang(normalizeNullable(request.lang()));
        movie.setTmdbType(normalizeNullable(request.tmdbType()));
        movie.setTmdbVoteAverage(request.tmdbVoteAverage());
        movie.setTmdbVoteCount(request.tmdbVoteCount());
        movie.setPopularityScore(request.popularityScore());
        movie.setReleaseRank(request.releaseRank());
        movie.setCategories(resolveCategories(request.categorySlugs()));
        movie.setCountries(resolveCountries(request.countrySlugs()));
    }

    private Set<MovieCategory> resolveCategories(List<String> categorySlugs) {
        return categorySlugs.stream()
                .map(this::normalizeSlug)
                .map(slug -> movieCategoryRepository.findBySlug(slug)
                        .orElseThrow(() -> new IllegalArgumentException("Unknown category slug: " + slug)))
                .collect(LinkedHashSet::new, Set::add, Set::addAll);
    }

    private Set<MovieCountry> resolveCountries(List<String> countrySlugs) {
        return countrySlugs.stream()
                .map(this::normalizeSlug)
                .map(slug -> movieCountryRepository.findBySlug(slug)
                        .orElseThrow(() -> new IllegalArgumentException("Unknown country slug: " + slug)))
                .collect(LinkedHashSet::new, Set::add, Set::addAll);
    }

    private String normalizeSlug(String value) {
        String normalized = value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
        if (normalized.isBlank()) {
            throw new IllegalArgumentException("Movie slug is required");
        }
        return normalized;
    }

    private String normalizeNullable(String value) {
        if (value == null) {
            return null;
        }
        String normalized = value.trim();
        return normalized.isEmpty() ? null : normalized;
    }

    private AdminMovieResponse toAdminResponse(Movie movie) {
        return new AdminMovieResponse(
                movie.getId().toString(),
                movie.getSlug(),
                movie.getName(),
                movie.getOriginName(),
                movie.getContent(),
                movie.getPosterUrl(),
                movie.getThumbUrl(),
                movie.getTrailerUrl(),
                movie.getReleaseYear(),
                movie.getTime(),
                movie.getEpisodeCurrent(),
                movie.getEpisodeTotal(),
                movie.getQuality(),
                movie.getLang(),
                movie.getTmdbType(),
                movie.getTmdbVoteAverage(),
                movie.getTmdbVoteCount(),
                movie.getPopularityScore(),
                movie.getReleaseRank(),
                movie.getCategories().stream().map(this::toTaxonomyResponse).toList(),
                movie.getCountries().stream().map(this::toTaxonomyResponse).toList(),
                movie.getCreatedAt(),
                movie.getUpdatedAt()
        );
    }

    private CatalogMovieTaxonomyResponse toTaxonomyResponse(MovieCategory category) {
        return new CatalogMovieTaxonomyResponse(
                category.getId().toString(),
                category.getName(),
                category.getSlug()
        );
    }

    private CatalogMovieTaxonomyResponse toTaxonomyResponse(MovieCountry country) {
        return new CatalogMovieTaxonomyResponse(
                country.getId().toString(),
                country.getName(),
                country.getSlug()
        );
    }
}
