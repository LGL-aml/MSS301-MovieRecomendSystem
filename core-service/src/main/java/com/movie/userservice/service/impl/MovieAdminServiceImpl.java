package com.movie.userservice.service.impl;

import com.movie.userservice.dto.request.BulkActionRequest;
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
import com.movie.userservice.service.ApiSyncService;
import com.movie.userservice.service.MovieAdminService;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class MovieAdminServiceImpl implements MovieAdminService {

    private final MovieRepository movieRepository;
    private final MovieCategoryRepository movieCategoryRepository;
    private final MovieCountryRepository movieCountryRepository;
    private final ApiSyncService apiSyncService;

    @Override
    @Transactional(readOnly = true)
    public Page<AdminMovieResponse> getMoviesForAdmin(String keyword, Pageable pageable) {
        return getMoviesByFilter(keyword, null, null, null, null, pageable);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<AdminMovieResponse> getMoviesByFilter(String keyword, Boolean visible, Boolean featured, Boolean hot, Integer year, Pageable pageable) {
        Specification<Movie> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (keyword != null && !keyword.trim().isEmpty()) {
                String likeKw = "%" + keyword.toLowerCase() + "%";
                predicates.add(cb.or(
                        cb.like(cb.lower(cb.coalesce(root.get("name"), "")), likeKw),
                        cb.like(cb.lower(cb.coalesce(root.get("originName"), "")), likeKw),
                        cb.like(cb.lower(cb.coalesce(root.get("localTitle"), "")), likeKw),
                        cb.like(cb.lower(cb.coalesce(root.get("slug"), "")), likeKw),
                        cb.like(cb.lower(cb.coalesce(root.get("externalId"), "")), likeKw)
                ));
            }
            if (visible != null) {
                predicates.add(cb.equal(root.get("isVisible"), visible));
            }
            if (featured != null) {
                predicates.add(cb.equal(root.get("isFeatured"), featured));
            }
            if (hot != null) {
                predicates.add(cb.equal(root.get("isHot"), hot));
            }
            if (year != null) {
                predicates.add(cb.equal(root.get("releaseYear"), year));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };

        Pageable sortedPageable = PageRequest.of(
                pageable.getPageNumber(),
                pageable.getPageSize(),
                pageable.getSort().isUnsorted() ? Sort.by(Sort.Order.desc("updatedAt")) : pageable.getSort()
        );

        return movieRepository.findAll(spec, sortedPageable).map(this::toAdminResponse);
    }

    @Override
    @Transactional(readOnly = true)
    public AdminMovieResponse getMovieForAdmin(String slug) {
        return movieRepository.findBySlug(slug)
                .map(this::toAdminResponse)
                .orElseThrow(() -> new AppException(ErrorCode.CATALOG_NOT_FOUND));
    }

    @Override
    @Transactional(readOnly = true)
    public AdminMovieResponse getMovieById(UUID movieId) {
        return movieRepository.findById(movieId)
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
    @Transactional(readOnly = true)
    public MovieAdminTaxonomiesResponse getTaxonomies() {
        List<CatalogMovieTaxonomyResponse> categories = movieCategoryRepository.findAllByOrderByNameAsc().stream()
                .map(this::toTaxonomyResponse)
                .toList();

        List<CatalogMovieTaxonomyResponse> countries = movieCountryRepository.findAllByOrderByNameAsc().stream()
                .map(this::toTaxonomyResponse)
                .toList();

        return new MovieAdminTaxonomiesResponse(categories, countries);
    }

    @Override
    @Transactional
    public void updateVisibility(UUID movieId, Boolean visible) {
        if (visible == null) return;
        Movie movie = movieRepository.findById(movieId).orElseThrow(() -> new AppException(ErrorCode.CATALOG_NOT_FOUND));
        movie.setVisible(visible);
        movieRepository.save(movie);
    }

    @Override
    @Transactional
    public void updateFeatured(UUID movieId, Boolean featured) {
        if (featured == null) return;
        Movie movie = movieRepository.findById(movieId).orElseThrow(() -> new AppException(ErrorCode.CATALOG_NOT_FOUND));
        movie.setFeatured(featured);
        movieRepository.save(movie);
    }

    @Override
    @Transactional
    public void updateHot(UUID movieId, Boolean hot) {
        if (hot == null) return;
        Movie movie = movieRepository.findById(movieId).orElseThrow(() -> new AppException(ErrorCode.CATALOG_NOT_FOUND));
        movie.setHot(hot);
        movieRepository.save(movie);
    }

    @Override
    @Transactional
    public void bulkAction(BulkActionRequest request) {
        List<UUID> ids = request.getMovieIds().stream().map(UUID::fromString).toList();
        List<Movie> movies = movieRepository.findAllById(ids);
        
        switch (request.getAction()) {
            case SHOW -> movies.forEach(m -> m.setVisible(true));
            case HIDE -> movies.forEach(m -> m.setVisible(false));
            case FEATURE -> movies.forEach(m -> m.setFeatured(true));
            case UNFEATURE -> movies.forEach(m -> m.setFeatured(false));
            case MARK_HOT -> movies.forEach(m -> m.setHot(true));
            case REMOVE_HOT -> movies.forEach(m -> m.setHot(false));
            case SYNC -> movies.forEach(m -> syncSingleMovie(m.getId()));
        }
        
        if (request.getAction() != BulkActionRequest.BulkAction.SYNC) {
            movieRepository.saveAll(movies);
        }
    }

    @Override
    @Transactional
    public void syncSingleMovie(UUID movieId) {
        Movie movie = movieRepository.findById(movieId)
                .orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND));

        if (movie.getSlug() != null && !movie.getSlug().isEmpty()) {
            apiSyncService.syncSingleMovieBySlug(movie.getSlug());
        }
    }

    @Override
    @Transactional
    public AdminMovieResponse updateOverrides(UUID movieId, com.movie.userservice.dto.request.MovieOverridesUpdateRequest request) {
        Movie movie = movieRepository.findById(movieId)
                .orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND));

        movie.setLocalTitle(request.getLocalTitle());
        movie.setLocalDescription(request.getLocalDescription());
        movie.setManualPosterUrl(request.getManualPosterUrl());
        movie.setSeoTitle(request.getSeoTitle());
        movie.setSeoDescription(request.getSeoDescription());
        movie.setAdminNote(request.getAdminNote());
        movie.setAdminStatusOverride(request.getAdminStatusOverride());
        if (request.getDisplayOrder() != null) {
            movie.setDisplayOrder(request.getDisplayOrder());
        }

        movieRepository.save(movie);
        return toAdminResponse(movie);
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
        if (categorySlugs == null) return new LinkedHashSet<>();
        return categorySlugs.stream()
                .map(this::normalizeSlug)
                .map(slug -> movieCategoryRepository.findBySlug(slug)
                        .orElseThrow(() -> new IllegalArgumentException("Unknown category slug: " + slug)))
                .collect(LinkedHashSet::new, Set::add, Set::addAll);
    }

    private Set<MovieCountry> resolveCountries(List<String> countrySlugs) {
        if (countrySlugs == null) return new LinkedHashSet<>();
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
                movie.isVisible(),
                movie.isFeatured(),
                movie.isHot(),
                movie.getDisplayOrder(),
                movie.getLocalTitle(),
                movie.getLocalDescription(),
                movie.getManualPosterUrl(),
                movie.getSeoTitle(),
                movie.getSeoDescription(),
                movie.getAdminNote(),
                movie.getAdminStatusOverride(),
                movie.getSourceModifiedAt(),
                movie.getTmdbId(),
                movie.getExternalId(),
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
