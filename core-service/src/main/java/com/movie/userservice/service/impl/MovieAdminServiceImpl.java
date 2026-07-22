package com.movie.userservice.service.impl;

import com.movie.userservice.dto.request.BulkActionRequest;
import com.movie.userservice.dto.request.AdminEpisodeUpdateRequest;
import com.movie.userservice.dto.request.MovieAvailabilityUpdateRequest;
import com.movie.userservice.dto.request.MovieLifecycleRequest;
import com.movie.userservice.dto.request.UpsertMovieRequest;
import com.movie.userservice.dto.response.AdminEpisodeResponse;
import com.movie.userservice.dto.response.AdminMovieResponse;
import com.movie.userservice.dto.response.CatalogMovieTaxonomyResponse;
import com.movie.userservice.dto.response.MovieReadinessResponse;
import com.movie.userservice.dto.response.MovieAdminTaxonomiesResponse;
import com.movie.userservice.entity.Episode;
import com.movie.userservice.entity.Movie;
import com.movie.userservice.entity.MovieCategory;
import com.movie.userservice.entity.MovieCountry;
import com.movie.userservice.exception.AppException;
import com.movie.userservice.exception.ErrorCode;
import com.movie.userservice.repository.MovieCategoryRepository;
import com.movie.userservice.repository.MovieCountryRepository;
import com.movie.userservice.repository.EpisodeRepository;
import com.movie.userservice.repository.MovieRepository;
import com.movie.userservice.service.AuditService;
import com.movie.userservice.service.ContentAccessService;
import com.movie.userservice.service.MovieAdminService;
import com.movie.userservice.enums.ContentLifecycleStatus;
import com.movie.userservice.enums.MovieSyncStatus;
import com.movie.userservice.enums.PremiumType;
import com.movie.userservice.util.JwtUserContext;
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
import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
public class MovieAdminServiceImpl implements MovieAdminService {

    private final MovieRepository movieRepository;
    private final MovieCategoryRepository movieCategoryRepository;
    private final MovieCountryRepository movieCountryRepository;
    private final EpisodeRepository episodeRepository;
    private final ContentAccessService contentAccessService;
    private final AuditService auditService;

    @Override
    @Transactional(readOnly = true)
    public Page<AdminMovieResponse> getMoviesForAdmin(String keyword, Pageable pageable) {
        return getMoviesByFilter(keyword, null, null, null, null, null, null, false, pageable);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<AdminMovieResponse> getMoviesByFilter(String keyword, Boolean visible, Boolean featured, Boolean hot,
                                                      Integer year, ContentLifecycleStatus lifecycleStatus,
                                                      MovieSyncStatus syncStatus, Boolean includeArchived, Pageable pageable) {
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
            if (lifecycleStatus != null) {
                if (lifecycleStatus == ContentLifecycleStatus.PUBLISHED) {
                    predicates.add(cb.or(
                            cb.equal(root.get("lifecycleStatus"), lifecycleStatus),
                            cb.and(cb.isNull(root.get("lifecycleStatus")), cb.isTrue(root.get("isVisible")))
                    ));
                } else if (lifecycleStatus == ContentLifecycleStatus.DRAFT) {
                    predicates.add(cb.or(
                            cb.equal(root.get("lifecycleStatus"), lifecycleStatus),
                            cb.and(cb.isNull(root.get("lifecycleStatus")), cb.isFalse(root.get("isVisible")))
                    ));
                } else {
                    predicates.add(cb.equal(root.get("lifecycleStatus"), lifecycleStatus));
                }
            } else if (!Boolean.TRUE.equals(includeArchived)) {
                predicates.add(cb.or(
                        cb.notEqual(root.get("lifecycleStatus"), ContentLifecycleStatus.ARCHIVED),
                        cb.isNull(root.get("lifecycleStatus"))
                ));
            }
            if (syncStatus != null) {
                if (syncStatus == MovieSyncStatus.HEALTHY) {
                    predicates.add(cb.or(
                            cb.equal(root.get("syncStatus"), syncStatus),
                            cb.and(cb.isNull(root.get("syncStatus")), cb.isNotNull(root.get("externalId")))
                    ));
                } else if (syncStatus == MovieSyncStatus.NEVER_SYNCED) {
                    predicates.add(cb.or(
                            cb.equal(root.get("syncStatus"), syncStatus),
                            cb.and(cb.isNull(root.get("syncStatus")), cb.isNull(root.get("externalId")))
                    ));
                } else {
                    predicates.add(cb.equal(root.get("syncStatus"), syncStatus));
                }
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
        movie.setVisible(false);
        movie.setLifecycleStatus(ContentLifecycleStatus.DRAFT);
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
        if (visible) {
            ensureReady(movie);
            movie.setLifecycleStatus(ContentLifecycleStatus.PUBLISHED);
            movie.setLastPublishedAt(LocalDateTime.now());
        } else {
            movie.setLifecycleStatus(ContentLifecycleStatus.UNPUBLISHED);
        }
        movie.setVisible(visible);
        movieRepository.save(movie);
        audit("MOVIE_VISIBILITY_CHANGED", movie, "visible=" + visible);
    }

    @Override
    @Transactional
    public void updateFeatured(UUID movieId, Boolean featured) {
        if (featured == null) return;
        Movie movie = movieRepository.findById(movieId).orElseThrow(() -> new AppException(ErrorCode.CATALOG_NOT_FOUND));
        if (featured) ensureReady(movie);
        movie.setFeatured(featured);
        movieRepository.save(movie);
        audit("MOVIE_FEATURED_CHANGED", movie, "featured=" + featured);
    }

    @Override
    @Transactional
    public void updateHot(UUID movieId, Boolean hot) {
        if (hot == null) return;
        Movie movie = movieRepository.findById(movieId).orElseThrow(() -> new AppException(ErrorCode.CATALOG_NOT_FOUND));
        if (hot) ensureReady(movie);
        movie.setHot(hot);
        movieRepository.save(movie);
        audit("MOVIE_HOT_CHANGED", movie, "hot=" + hot);
    }

    @Override
    @Transactional
    public void bulkAction(BulkActionRequest request) {
        List<UUID> ids = request.getMovieIds().stream().map(UUID::fromString).toList();
        List<Movie> movies = movieRepository.findAllById(ids);
        
        switch (request.getAction()) {
            case SHOW -> movies.forEach(m -> {
                ensureReady(m);
                m.setVisible(true);
                m.setLifecycleStatus(ContentLifecycleStatus.PUBLISHED);
                m.setLastPublishedAt(LocalDateTime.now());
            });
            case HIDE -> movies.forEach(m -> {
                m.setVisible(false);
                m.setLifecycleStatus(ContentLifecycleStatus.UNPUBLISHED);
            });
            case FEATURE -> movies.forEach(m -> {
                ensureReady(m);
                m.setFeatured(true);
            });
            case UNFEATURE -> movies.forEach(m -> m.setFeatured(false));
            case MARK_HOT -> movies.forEach(m -> {
                ensureReady(m);
                m.setHot(true);
            });
            case REMOVE_HOT -> movies.forEach(m -> m.setHot(false));
        }

        movieRepository.saveAll(movies);
        movies.forEach(movie -> audit("MOVIE_BULK_" + request.getAction().name(), movie, "bulk action"));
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
        audit("MOVIE_OVERRIDES_UPDATED", movie, "metadata overrides updated");
        return toAdminResponse(movie);
    }

    @Override
    @Transactional(readOnly = true)
    public MovieReadinessResponse getReadiness(UUID movieId) {
        Movie movie = movieRepository.findById(movieId)
                .orElseThrow(() -> new AppException(ErrorCode.CATALOG_NOT_FOUND));
        return evaluateReadiness(movie);
    }

    @Override
    @Transactional(readOnly = true)
    public List<AdminEpisodeResponse> getEpisodes(UUID movieId) {
        if (!movieRepository.existsById(movieId)) {
            throw new AppException(ErrorCode.CATALOG_NOT_FOUND);
        }
        return episodeRepository.findByMovieIdOrderBySortOrderAsc(movieId).stream()
                .map(this::toEpisodeResponse)
                .toList();
    }

    @Override
    @Transactional
    public AdminEpisodeResponse updateEpisode(UUID movieId, UUID episodeId, AdminEpisodeUpdateRequest request) {
        Episode episode = episodeRepository.findById(episodeId)
                .filter(candidate -> candidate.getMovieId().equals(movieId))
                .orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND));
        if (request.active() != null) episode.setActive(request.active());
        if (request.sortOrder() != null) episode.setSortOrder(request.sortOrder());
        Episode saved = episodeRepository.save(episode);
        auditService.log(JwtUserContext.getCurrentAccountIdOrNull(), "MOVIE_EPISODE_UPDATED", "MOVIE",
                movieId.toString(), "episode=" + episodeId + ", active=" + saved.isActive()
                        + ", sortOrder=" + saved.getSortOrder() + reasonDetail(request.reason()));
        return toEpisodeResponse(saved);
    }

    @Override
    @Transactional
    public AdminMovieResponse updateAvailability(UUID movieId, MovieAvailabilityUpdateRequest request) {
        Movie movie = movieRepository.findById(movieId)
                .orElseThrow(() -> new AppException(ErrorCode.CATALOG_NOT_FOUND));
        validateAvailability(request.availabilityStartAt(), request.availabilityEndAt());
        if (request.premiumType() == PremiumType.FREEMIUM
                && (request.freeEpisodeLimit() == null || request.freeEpisodeLimit() < 1)) {
            throw new IllegalArgumentException("FREEMIUM content requires at least one free episode");
        }
        movie.setPremiumType(request.premiumType());
        if (request.freeEpisodeLimit() != null) movie.setFreeEpisodeLimit(request.freeEpisodeLimit());
        movie.setAvailabilityStartAt(request.availabilityStartAt());
        movie.setAvailabilityEndAt(request.availabilityEndAt());
        LocalDateTime now = LocalDateTime.now();
        if (request.availabilityStartAt() != null && request.availabilityStartAt().isAfter(now)) {
            movie.setVisible(false);
            movie.setLifecycleStatus(ContentLifecycleStatus.SCHEDULED);
        } else if (request.availabilityEndAt() != null && !request.availabilityEndAt().isAfter(now)) {
            movie.setVisible(false);
            movie.setLifecycleStatus(ContentLifecycleStatus.UNPUBLISHED);
        }
        movieRepository.save(movie);
        audit("MOVIE_AVAILABILITY_UPDATED", movie,
                "premiumType=" + request.premiumType() + ", start=" + request.availabilityStartAt()
                        + ", end=" + request.availabilityEndAt() + reasonDetail(request.reason()));
        return toAdminResponse(movie);
    }

    @Override
    @Transactional
    public AdminMovieResponse transitionLifecycle(UUID movieId, ContentLifecycleStatus target, MovieLifecycleRequest request) {
        Movie movie = movieRepository.findById(movieId)
                .orElseThrow(() -> new AppException(ErrorCode.CATALOG_NOT_FOUND));
        MovieLifecycleRequest safeRequest = request == null ? new MovieLifecycleRequest(null, null, null) : request;
        LocalDateTime now = LocalDateTime.now();
        ContentLifecycleStatus currentStatus = effectiveLifecycleStatus(movie);

        if (currentStatus == target) {
            throw new IllegalArgumentException("Movie is already in lifecycle state: " + target);
        }
        if (currentStatus == ContentLifecycleStatus.ARCHIVED
                && (target == ContentLifecycleStatus.PUBLISHED || target == ContentLifecycleStatus.SCHEDULED)) {
            throw new IllegalArgumentException("Archived content must be restored before publication");
        }

        if (safeRequest.unpublishAt() != null || safeRequest.publishAt() != null) {
            LocalDateTime start = safeRequest.publishAt() != null ? safeRequest.publishAt() : movie.getAvailabilityStartAt();
            LocalDateTime end = safeRequest.unpublishAt() != null ? safeRequest.unpublishAt() : movie.getAvailabilityEndAt();
            validateAvailability(start, end);
            movie.setAvailabilityStartAt(start);
            movie.setAvailabilityEndAt(end);
        }

        switch (target) {
            case NEEDS_REVIEW -> {
                movie.setVisible(false);
                movie.setLifecycleStatus(ContentLifecycleStatus.NEEDS_REVIEW);
            }
            case READY -> {
                ensureReady(movie);
                movie.setVisible(false);
                movie.setLifecycleStatus(ContentLifecycleStatus.READY);
            }
            case SCHEDULED -> {
                ensureReady(movie);
                if (safeRequest.publishAt() == null || !safeRequest.publishAt().isAfter(now)) {
                    throw new IllegalArgumentException("Scheduled publication requires a future publishAt");
                }
                movie.setAvailabilityStartAt(safeRequest.publishAt());
                movie.setVisible(false);
                movie.setLifecycleStatus(ContentLifecycleStatus.SCHEDULED);
            }
            case PUBLISHED -> {
                ensureReady(movie);
                if (movie.getAvailabilityStartAt() != null && movie.getAvailabilityStartAt().isAfter(now)) {
                    movie.setAvailabilityStartAt(now);
                }
                if (movie.getAvailabilityEndAt() != null && !movie.getAvailabilityEndAt().isAfter(now)) {
                    throw new IllegalArgumentException("Cannot publish content after its availability window ended");
                }
                movie.setVisible(true);
                movie.setLifecycleStatus(ContentLifecycleStatus.PUBLISHED);
                movie.setLastPublishedAt(now);
                if (movie.getAvailabilityStartAt() == null) movie.setAvailabilityStartAt(now);
            }
            case UNPUBLISHED -> {
                requireReason(safeRequest.reason(), "Unpublish");
                movie.setVisible(false);
                movie.setLifecycleStatus(ContentLifecycleStatus.UNPUBLISHED);
            }
            case ARCHIVED -> {
                requireReason(safeRequest.reason(), "Archive");
                movie.setVisible(false);
                movie.setFeatured(false);
                movie.setHot(false);
                movie.setLifecycleStatus(ContentLifecycleStatus.ARCHIVED);
            }
            case DRAFT -> {
                movie.setVisible(false);
                movie.setLifecycleStatus(ContentLifecycleStatus.DRAFT);
            }
        }

        movieRepository.save(movie);
        audit("MOVIE_LIFECYCLE_CHANGED", movie,
                "target=" + target + reasonDetail(safeRequest.reason()));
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

    private MovieReadinessResponse evaluateReadiness(Movie movie) {
        List<String> issues = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        int totalChecks = 9;
        long activeEpisodes = episodeRepository.countByMovieIdAndIsActiveTrue(movie.getId());
        long playableEpisodes = episodeRepository.countPlayableByMovieId(movie.getId());

        if (isBlank(movie.getDisplayTitle())) issues.add("Thiếu tên hiển thị");
        if (isBlank(movie.getDisplayDescription())) issues.add("Thiếu mô tả");
        if (isBlank(movie.getDisplayPoster())) issues.add("Thiếu poster");
        if (movie.getReleaseYear() == null) issues.add("Thiếu năm phát hành");
        if (movie.getCategories() == null || movie.getCategories().isEmpty()) issues.add("Thiếu thể loại");
        if (activeEpisodes == 0) issues.add("Không có tập đang hoạt động");
        if (playableEpisodes == 0) issues.add("Không có nguồn phát HLS hợp lệ");

        PremiumType effectivePremiumType = contentAccessService.getEffectivePremiumType(movie);
        if (effectivePremiumType == PremiumType.FREEMIUM
                && (movie.getFreeEpisodeLimit() == null || movie.getFreeEpisodeLimit() < 1)) {
            issues.add("Gói FREEMIUM phải có ít nhất một tập miễn phí");
        }
        if (!isAvailabilityValid(movie.getAvailabilityStartAt(), movie.getAvailabilityEndAt())) {
            issues.add("Khoảng thời gian khả dụng không hợp lệ");
        }

        if (movie.getCountries() == null || movie.getCountries().isEmpty()) warnings.add("Chưa khai báo quốc gia");
        if (isBlank(movie.getSeoTitle())) warnings.add("Chưa có SEO title");
        if (movie.getSyncStatus() == MovieSyncStatus.FAILED) warnings.add("Lần đồng bộ gần nhất thất bại");

        return new MovieReadinessResponse(
                movie.getId().toString(), issues.isEmpty(), totalChecks - issues.size(), totalChecks,
                activeEpisodes, playableEpisodes, List.copyOf(issues), List.copyOf(warnings)
        );
    }

    private void ensureReady(Movie movie) {
        MovieReadinessResponse readiness = evaluateReadiness(movie);
        if (!readiness.ready()) {
            throw new IllegalArgumentException("Movie is not ready to publish: " + String.join("; ", readiness.blockingIssues()));
        }
    }

    private AdminEpisodeResponse toEpisodeResponse(Episode episode) {
        boolean playable = episode.isActive() && !isBlank(episode.getSourceM3u8Link());
        return new AdminEpisodeResponse(
                episode.getId().toString(), episode.getMovieId().toString(), episode.getSourceServerName(),
                episode.getSourceEpisodeName(), episode.getEpisodeSlug(), episode.getEpisodeFilename(),
                episode.getSourceLink(), episode.getSourceM3u8Link(), episode.getSortOrder(), episode.isActive(),
                playable, episode.getCreatedAt(), episode.getUpdatedAt()
        );
    }

    private ContentLifecycleStatus effectiveLifecycleStatus(Movie movie) {
        if (movie.getLifecycleStatus() != null) return movie.getLifecycleStatus();
        return movie.isVisible() ? ContentLifecycleStatus.PUBLISHED : ContentLifecycleStatus.DRAFT;
    }

    private MovieSyncStatus effectiveSyncStatus(Movie movie) {
        if (movie.getSyncStatus() != null) return movie.getSyncStatus();
        return movie.getSourceModifiedAt() == null ? MovieSyncStatus.NEVER_SYNCED : MovieSyncStatus.HEALTHY;
    }

    private void validateAvailability(LocalDateTime start, LocalDateTime end) {
        if (!isAvailabilityValid(start, end)) {
            throw new IllegalArgumentException("Availability end must be after availability start");
        }
    }

    private boolean isAvailabilityValid(LocalDateTime start, LocalDateTime end) {
        return start == null || end == null || end.isAfter(start);
    }

    private void requireReason(String reason, String action) {
        if (isBlank(reason)) throw new IllegalArgumentException(action + " requires a reason");
    }

    private String reasonDetail(String reason) {
        return isBlank(reason) ? "" : ", reason=" + truncate(reason.trim(), 500);
    }

    private void audit(String action, Movie movie, String detail) {
        auditService.log(JwtUserContext.getCurrentAccountIdOrNull(), action, "MOVIE", movie.getId().toString(), detail);
    }

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private String truncate(String value, int maxLength) {
        if (value == null) return "unknown";
        return value.length() <= maxLength ? value : value.substring(0, maxLength);
    }

    private AdminMovieResponse toAdminResponse(Movie movie) {
        MovieReadinessResponse readiness = evaluateReadiness(movie);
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
                movie.getUpdatedAt(),
                movie.getPremiumType(),
                movie.getFreeEpisodeLimit(),
                effectiveLifecycleStatus(movie),
                movie.getAvailabilityStartAt(),
                movie.getAvailabilityEndAt(),
                movie.getLastPublishedAt(),
                effectiveSyncStatus(movie),
                movie.getLastSyncAt(),
                movie.getLastSyncError(),
                readiness.activeEpisodeCount(),
                readiness.playableEpisodeCount(),
                readiness.ready(),
                readiness.blockingIssues()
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
