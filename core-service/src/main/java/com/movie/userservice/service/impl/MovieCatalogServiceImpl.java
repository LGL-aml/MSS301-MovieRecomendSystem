package com.movie.userservice.service.impl;

import com.movie.userservice.dto.response.CatalogCategoryResponse;
import com.movie.userservice.dto.response.CatalogMovieListResponse;
import com.movie.userservice.dto.response.CatalogMoviePageResponse;
import com.movie.userservice.dto.response.CatalogMovieResponse;
import com.movie.userservice.dto.response.CatalogMovieTaxonomyResponse;
import com.movie.userservice.dto.response.CatalogMovieTmdbResponse;
import com.movie.userservice.dto.response.CatalogPaginationResponse;
import com.movie.userservice.dto.response.CatalogServerResponse;
import com.movie.userservice.dto.response.CatalogEpisodeResponse;
import com.movie.userservice.dto.response.MovieSearchSuggestionResponse;
import com.movie.userservice.dto.response.HomeHeroItemResponse;
import com.movie.userservice.dto.response.HomeHeroResponse;
import com.movie.userservice.entity.Episode;
import com.movie.userservice.entity.EditorialPlacement;
import com.movie.userservice.entity.Movie;
import com.movie.userservice.entity.MovieCategory;
import com.movie.userservice.entity.MovieCountry;
import com.movie.userservice.enums.PremiumType;
import com.movie.userservice.exception.AppException;
import com.movie.userservice.exception.ErrorCode;
import com.movie.userservice.repository.EpisodeRepository;
import com.movie.userservice.repository.EditorialPlacementRepository;
import com.movie.userservice.repository.MovieCategoryRepository;
import com.movie.userservice.repository.MovieCountryRepository;
import com.movie.userservice.repository.MovieRepository;
import com.movie.userservice.search.MovieSearchRepository;
import com.movie.userservice.search.MovieSearchRepository.MovieSearchPage;
import com.movie.userservice.search.MovieSearchRepository.MovieSearchQuery;
import com.movie.userservice.search.MovieSearchRepository.SearchIndexUnavailableException;
import com.movie.userservice.enums.ContentLifecycleStatus;
import com.movie.userservice.util.MoviePublicationPolicy;
import com.movie.userservice.search.meili.MeilisearchSearchRepository;
import com.movie.userservice.search.meili.MeilisearchUnavailableException;
import com.movie.userservice.search.metarank.MetarankClient;
import com.movie.userservice.search.metarank.MetarankClient.Candidate;
import com.movie.userservice.service.ApiSyncService;
import com.movie.userservice.service.CloudinaryMediaService;
import com.movie.userservice.service.ContentAccessService;
import com.movie.userservice.service.MovieCatalogService;
import com.movie.userservice.service.RecommendationTrendingClient;
import com.movie.userservice.service.RecommendationTrendingClient.TrendingSignal;
import com.movie.userservice.service.StreamTokenService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;

import java.text.Normalizer;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
@Slf4j
public class MovieCatalogServiceImpl implements MovieCatalogService {

    private final MovieRepository movieRepository;
    private final MovieCategoryRepository movieCategoryRepository;
    private final MovieCountryRepository movieCountryRepository;
    private final EpisodeRepository episodeRepository;
    private final EditorialPlacementRepository editorialPlacementRepository;
    private final ApiSyncService apiSyncService;
    private final StreamTokenService streamTokenService;
    private final ContentAccessService contentAccessService;
    private final MovieSearchRepository movieSearchRepository;
    private final MeilisearchSearchRepository meilisearchSearchRepository;
    private final MetarankClient metarankClient;
    private final RecommendationTrendingClient recommendationTrendingClient;
    private final CloudinaryMediaService cloudinaryMediaService;

    @Value("${app.home.hero.editorial-slots:3}")
    private int heroEditorialSlots;

    @Value("${app.home.trending-window-days:7}")
    private int trendingWindowDays;

    @Override
    public CatalogMoviePageResponse getAllMovies(int page, int limit) {
        Page<Movie> movies = movieRepository.findAllByIsVisibleTrueOrderByReleaseRankDesc(pageRequest(page, limit));
        return new CatalogMoviePageResponse(
                "Tat ca phim",
                movies.getContent().stream().map(this::toMovieResponse).toList(),
                toPagination(movies)
        );
    }

    @Override
    public CatalogMoviePageResponse getLatestMovies(int page, int limit) {
        Page<Movie> movies = movieRepository.findAllByIsVisibleTrueOrderByReleaseRankDesc(pageRequest(page, limit));
        return new CatalogMoviePageResponse(
                "Phim moi cap nhat",
                movies.getContent().stream().map(this::toMovieResponse).toList(),
                toPagination(movies)
        );
    }

    @Override
    public HomeHeroResponse getHeroMovies(int limit) {
        int normalizedLimit = Math.min(Math.max(limit, 1), 10);
        LinkedHashMap<String, HomePlacement> placements = new LinkedHashMap<>();

        int editorialLimit = Math.min(Math.max(heroEditorialSlots, 0), normalizedLimit);
        List<EditorialPlacement> effectiveEditorial = editorialPlacementRepository.findEffective(
                "HERO", "home-hero", LocalDateTime.now());
        Map<UUID, Movie> editorialMovies = movieRepository.findAllById(
                        effectiveEditorial.stream().map(EditorialPlacement::getMovieId).toList())
                .stream().collect(Collectors.toMap(Movie::getId, movie -> movie));
        for (EditorialPlacement editorialPlacement : effectiveEditorial) {
            Movie movie = editorialMovies.get(editorialPlacement.getMovieId());
            if (movie != null && movie.isVisible() && placements.size() < editorialLimit) {
                placements.putIfAbsent(movie.getSlug(), new HomePlacement(movie, "editorial", null));
            }
        }

        if (placements.size() < editorialLimit) {
            movieRepository.findAllByIsFeaturedTrueAndIsVisibleTrueOrderByDisplayOrderDescPopularityScoreDesc(
                            pageRequest(1, Math.max(editorialLimit * 2, 1)))
                    .getContent().stream()
                    .limit(editorialLimit - placements.size())
                    .forEach(movie -> placements.putIfAbsent(movie.getSlug(), new HomePlacement(movie, "editorial", null)));
        }

        List<TrendingSignal> signals = recommendationTrendingClient.getSignals(normalizedLimit * 4, trendingWindowDays);
        Map<String, Movie> trendingMovies = moviesBySlug(signals.stream().map(TrendingSignal::movieId).toList());
        for (TrendingSignal signal : signals) {
            Movie movie = trendingMovies.get(signal.movieId());
            if (movie != null && placements.size() < normalizedLimit) {
                placements.putIfAbsent(movie.getSlug(), new HomePlacement(movie, "behavioral_trending", signal.score()));
            }
        }

        if (placements.size() < normalizedLimit) {
            movieRepository.findAllByIsHotTrueAndIsVisibleTrueOrderByDisplayOrderDescPopularityScoreDesc(
                            pageRequest(1, normalizedLimit))
                    .forEach(movie -> placements.putIfAbsent(movie.getSlug(), new HomePlacement(movie, "catalog_hot", null)));
        }
        if (placements.size() < normalizedLimit) {
            movieRepository.findAllByIsVisibleTrueOrderByPopularityScoreDescReleaseRankDesc(
                            pageRequest(1, normalizedLimit * 2))
                    .forEach(movie -> placements.putIfAbsent(movie.getSlug(), new HomePlacement(movie, "catalog_fallback", null)));
        }

        List<HomeHeroItemResponse> items = new ArrayList<>();
        int position = 1;
        for (HomePlacement placement : placements.values()) {
            if (items.size() >= normalizedLimit) break;
            items.add(new HomeHeroItemResponse(
                    toMovieResponse(placement.movie()), placement.source(), placement.trendScore(), position++));
        }
        return new HomeHeroResponse(
                "Phim đáng chú ý",
                "editorial_then_behavioral_trending_then_catalog_fallback",
                trendingWindowDays,
                Instant.now(),
                items
        );
    }

    @Override
    public CatalogMovieListResponse getTrendingMovies(int limit) {
        int normalizedLimit = Math.min(Math.max(limit, 1), 48);
        LinkedHashMap<String, Movie> ranked = new LinkedHashMap<>();
        List<TrendingSignal> signals = recommendationTrendingClient.getSignals(normalizedLimit * 3, trendingWindowDays);
        Map<String, Movie> bySlug = moviesBySlug(signals.stream().map(TrendingSignal::movieId).toList());
        signals.forEach(signal -> {
            Movie movie = bySlug.get(signal.movieId());
            if (movie != null) ranked.putIfAbsent(movie.getSlug(), movie);
        });
        if (ranked.size() < normalizedLimit) {
            movieRepository.findAllByIsVisibleTrueOrderByPopularityScoreDescReleaseRankDesc(
                            pageRequest(1, normalizedLimit * 2))
                    .forEach(movie -> ranked.putIfAbsent(movie.getSlug(), movie));
        }
        return new CatalogMovieListResponse(
                "Thịnh hành trong " + trendingWindowDays + " ngày",
                ranked.values().stream().limit(normalizedLimit).map(this::toMovieResponse).toList()
        );
    }

    private Map<String, Movie> moviesBySlug(List<String> slugs) {
        if (slugs.isEmpty()) return Map.of();
        return movieRepository.findAllBySlugInAndIsVisibleTrue(slugs).stream()
                .collect(Collectors.toMap(Movie::getSlug, movie -> movie, (left, right) -> left));
    }

    private record HomePlacement(Movie movie, String source, Double trendScore) {
    }

    @Override
    public CatalogMovieListResponse getMoviesByCountry(String countrySlug, int limit) {
        MovieCountry country = movieCountryRepository.findBySlug(countrySlug)
                .orElseThrow(() -> new AppException(ErrorCode.CATALOG_NOT_FOUND));
        Page<Movie> movies = movieRepository.findByCountriesSlugAndIsVisibleTrueOrderByPopularityScoreDescReleaseRankDesc(
                countrySlug,
                pageRequest(1, limit)
        );
        return new CatalogMovieListResponse(
                "Phim " + country.getName() + " moi",
                movies.getContent().stream().map(this::toMovieResponse).toList()
        );
    }

    @Override
    public CatalogMoviePageResponse getMoviesByCategory(String categorySlug, int page, int limit) {
        List<String> categorySlugs = expandCategoryAliases(categorySlug);
        MovieCategory category = categorySlugs.stream()
                .map(movieCategoryRepository::findBySlug)
                .flatMap(java.util.Optional::stream)
                .findFirst()
                .orElseThrow(() -> new AppException(ErrorCode.CATALOG_NOT_FOUND));
        Page<Movie> movies = movieRepository.findByCategoriesSlugInAndIsVisibleTrueOrderByPopularityScoreDescReleaseRankDesc(
                categorySlugs,
                pageRequest(page, limit)
        );
        return new CatalogMoviePageResponse(
                "The loai " + category.getName(),
                movies.getContent().stream().map(this::toMovieResponse).toList(),
                toPagination(movies)
        );
    }

    @Override
    public CatalogMoviePageResponse searchMovies(String keyword, String category, String country, Integer year,
                                                 String lang, String type, int page, int limit, String sortField,
                                                 String sortType, String sessionId) {
        String normalizedKeyword = keyword == null ? "" : keyword.trim();
        String tmdbTypeFilter = mapToTmdbType(type);

        if (!normalizedKeyword.isBlank()) {
            try {
                return hybridSearch(
                        normalizedKeyword,
                        category,
                        country,
                        year,
                        lang,
                        tmdbTypeFilter,
                        page,
                        limit,
                        sortField,
                        sortType,
                        sessionId);
            } catch (SearchIndexUnavailableException | DataAccessException exception) {
                log.warn("Hybrid movie search unavailable; using catalog fallback: {}",
                        exception.getMessage());
            }
        }

        Specification<Movie> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();

            // Must be visible
            predicates.add(cb.isTrue(root.get("isVisible")));
            predicates.add(cb.or(
                    cb.isNull(root.get("lifecycleStatus")),
                    cb.equal(root.get("lifecycleStatus"), ContentLifecycleStatus.PUBLISHED)));
            LocalDateTime now = LocalDateTime.now();
            predicates.add(cb.or(
                    cb.isNull(root.get("availabilityStartAt")),
                    cb.lessThanOrEqualTo(root.get("availabilityStartAt"), now)));
            predicates.add(cb.or(
                    cb.isNull(root.get("availabilityEndAt")),
                    cb.greaterThan(root.get("availabilityEndAt"), now)));

            // Keyword filter
            if (!normalizedKeyword.isEmpty()) {
                String likeKw = "%" + normalizedKeyword.toLowerCase() + "%";
                Predicate nameMatch = cb.like(cb.lower(root.get("name")), likeKw);
                Predicate originNameMatch = cb.like(cb.lower(root.get("originName")), likeKw);
                Predicate localTitleMatch = cb.like(cb.lower(root.get("localTitle")), likeKw);
                Predicate contentMatch = cb.like(cb.lower(cb.coalesce(root.get("content"), "")), likeKw);
                Predicate actorMatch = cb.like(cb.lower(cb.coalesce(root.get("actor"), "")), likeKw);
                Predicate directorMatch = cb.like(cb.lower(cb.coalesce(root.get("director"), "")), likeKw);
                
                // Join categories and countries for keyword search if needed
                // Note: to avoid multiple joins affecting pagination, we can use subqueries
                jakarta.persistence.criteria.Subquery<Integer> catSubquery = query.subquery(Integer.class);
                jakarta.persistence.criteria.Root<Movie> catRoot = catSubquery.from(Movie.class);
                Join<Movie, MovieCategory> catJoin = catRoot.join("categories");
                catSubquery.select(cb.literal(1))
                           .where(cb.equal(catRoot, root), cb.like(cb.lower(catJoin.get("name")), likeKw));

                jakarta.persistence.criteria.Subquery<Integer> countrySubquery = query.subquery(Integer.class);
                jakarta.persistence.criteria.Root<Movie> countryRoot = countrySubquery.from(Movie.class);
                Join<Movie, MovieCountry> countryJoin = countryRoot.join("countries");
                countrySubquery.select(cb.literal(1))
                               .where(cb.equal(countryRoot, root), cb.like(cb.lower(countryJoin.get("name")), likeKw));

                predicates.add(cb.or(nameMatch, originNameMatch, localTitleMatch, contentMatch, actorMatch, directorMatch, cb.exists(catSubquery), cb.exists(countrySubquery)));
            }

            // Category filter (anime ↔ hoat-hinh share the same catalog bucket)
            if (category != null && !category.isEmpty()) {
                Join<Movie, MovieCategory> categoryJoin = root.join("categories", JoinType.INNER);
                List<String> categorySlugs = expandCategoryAliases(category);
                predicates.add(categoryJoin.get("slug").in(categorySlugs));
            }

            // Country filter
            if (country != null && !country.isEmpty()) {
                Join<Movie, MovieCountry> countryJoin = root.join("countries", JoinType.INNER);
                predicates.add(cb.equal(countryJoin.get("slug"), country));
            }

            // Year filter
            if (year != null) {
                predicates.add(cb.equal(root.get("releaseYear"), year));
            }

            // Lang filter
            if (lang != null && !lang.isEmpty()) {
                predicates.add(cb.equal(cb.lower(root.get("lang")), lang.toLowerCase()));
            }

            // Type filter (single vs series) mapped onto tmdbType (movie/tv)
            if (tmdbTypeFilter != null) {
                predicates.add(cb.equal(cb.lower(root.get("tmdbType")), tmdbTypeFilter));
            }

            return cb.and(predicates.toArray(new Predicate[0]));
        };

        // Determine sort
        String entitySortField = switch (sortField != null ? sortField : "") {
            case "_id" -> "id";
            case "year" -> "releaseYear";
            default -> "updatedAt"; // modified.time
        };
        
        Sort.Direction direction = "asc".equalsIgnoreCase(sortType) ? Sort.Direction.ASC : Sort.Direction.DESC;
        Sort sort = Sort.by(direction, entitySortField);
        if ("releaseYear".equals(entitySortField)) {
            // A year alone contains many ties. Prefer the latest catalog update,
            // then keep a deterministic rank/id order across page refreshes.
            // Spring Data Criteria does not support Sort.NullHandling here.
            sort = sort
                    .and(Sort.by(Sort.Direction.DESC, "updatedAt"))
                    .and(Sort.by(Sort.Direction.DESC, "releaseRank"))
                    .and(Sort.by(Sort.Direction.ASC, "id"));
        } else if ("updatedAt".equals(entitySortField)) {
            sort = sort
                    .and(Sort.by(Sort.Direction.DESC, "releaseRank"))
                    .and(Sort.by(Sort.Direction.ASC, "id"));
        }

        Pageable pageable = PageRequest.of(Math.max(1, page) - 1, Math.min(Math.max(limit, 1), 48), sort);
        Page<Movie> movies = movieRepository.findAll(spec, pageable);

        return new CatalogMoviePageResponse(
                normalizedKeyword.isBlank() ? "Tìm kiếm phim" : "Kết quả cho: " + normalizedKeyword,
                movies.getContent().stream().map(this::toMovieResponse).toList(),
                toPagination(movies)
        );
    }

    @Override
    public List<MovieSearchSuggestionResponse> searchSuggestions(String query, int limit) {
        String keyword = query == null ? "" : query.trim();
        if (keyword.length() < 2) {
            return List.of();
        }
        int normalizedLimit = Math.min(Math.max(limit, 1), 10);
        try {
            MovieSearchPage result = searchWithFallback(new MovieSearchQuery(
                    keyword,
                    List.of(),
                    null,
                    null,
                    null,
                    null,
                    normalizedLimit,
                    0,
                    "relevance",
                    "desc",
                    false,
                    false));
            Map<UUID, Movie> moviesById = movieRepository.findAllById(
                            result.hits().stream().map(MovieSearchRepository.MovieSearchHit::movieId).toList())
                    .stream()
                    .filter(movie -> MoviePublicationPolicy.isPubliclyAvailable(movie, LocalDateTime.now()))
                    .collect(Collectors.toMap(Movie::getId, movie -> movie));
            return result.hits().stream()
                    .map(hit -> moviesById.get(hit.movieId()))
                    .filter(java.util.Objects::nonNull)
                    .map(movie -> new MovieSearchSuggestionResponse(
                            movie.getId(),
                            movie.getSlug(),
                            movie.getDisplayTitle(),
                            movie.getOriginName(),
                            movie.getDisplayPoster(),
                            movie.getReleaseYear(),
                            movie.getQuality()))
                    .toList();
        } catch (SearchIndexUnavailableException | DataAccessException exception) {
            log.warn("Movie suggestions unavailable: {}", exception.getMessage());
            return List.of();
        }
    }

    private CatalogMoviePageResponse hybridSearch(
            String keyword,
            String category,
            String country,
            Integer year,
            String lang,
            String tmdbType,
            int page,
            int limit,
            String sortField,
            String sortType,
            String sessionId
    ) {
        int normalizedPage = Math.max(page, 1);
        int normalizedLimit = Math.min(Math.max(limit, 1), 48);
        String searchSortField = switch (sortField == null ? "" : sortField) {
            case "year" -> "year";
            case "popularity" -> "popularity";
            case "modified.time", "updated" -> "updated";
            default -> "relevance";
        };
        MovieSearchPage result = searchWithFallback(new MovieSearchQuery(
                keyword,
                category == null || category.isBlank() ? List.of() : expandCategoryAliases(category),
                blankToNull(country),
                year,
                blankToNull(lang),
                tmdbType,
                normalizedLimit,
                (normalizedPage - 1) * normalizedLimit,
                searchSortField,
                sortType,
                false,
                true));
        List<UUID> ids = result.hits().stream()
                .map(MovieSearchRepository.MovieSearchHit::movieId)
                .toList();
        Map<UUID, Movie> moviesById = movieRepository.findAllById(ids).stream()
                .collect(Collectors.toMap(Movie::getId, movie -> movie));
        Map<UUID, Double> scoreById = result.hits().stream().collect(Collectors.toMap(
                MovieSearchRepository.MovieSearchHit::movieId,
                MovieSearchRepository.MovieSearchHit::score,
                Math::max));
        List<Movie> candidates = ids.stream()
                .map(moviesById::get)
                .filter(java.util.Objects::nonNull)
                .filter(movie -> MoviePublicationPolicy.isPubliclyAvailable(movie, LocalDateTime.now()))
                .toList();
        UUID searchRequestId = UUID.randomUUID();
        UUID userId = getCurrentUserId();
        List<Candidate> rankingCandidates = candidates.stream().map(movie -> new Candidate(
                        movie.getSlug(),
                        scoreById.getOrDefault(movie.getId(), 0.0),
                        movie.getPopularityScore() == null ? 0 : movie.getPopularityScore(),
                        movie.getReleaseRank() == null ? 0 : movie.getReleaseRank(),
                        movie.getReleaseYear())).toList();
        MetarankClient.RerankResult reranked;
        if ("relevance".equals(searchSortField)) {
            reranked = metarankClient.rerank(
                    searchRequestId, keyword, userId, sessionId, rankingCandidates);
        } else {
            // Explicit year/popularity/update sorts are a user constraint, not a
            // learn-to-rank preference. Preserve them exactly while still logging attribution.
            reranked = new MetarankClient.RerankResult(rankingCandidates, "meilisearch-explicit-sort");
        }
        metarankClient.recordRanking(
                searchRequestId, keyword, userId, sessionId, reranked.candidates(), reranked.source());
        Map<String, Movie> moviesBySlug = candidates.stream()
                .collect(Collectors.toMap(Movie::getSlug, movie -> movie));
        List<CatalogMovieResponse> movies = reranked.candidates().stream()
                .map(Candidate::slug)
                .map(moviesBySlug::get)
                .filter(java.util.Objects::nonNull)
                .map(this::toMovieResponse)
                .toList();
        int totalPages = result.total() == 0
                ? 0
                : (int) Math.ceil(result.total() / (double) normalizedLimit);
        return new CatalogMoviePageResponse(
                "Kết quả cho: " + keyword,
                movies,
                new CatalogPaginationResponse(
                        result.total(),
                        normalizedLimit,
                        normalizedPage,
                        totalPages),
                searchRequestId,
                reranked.source(),
                result.backend(),
                result.degraded());
    }

    private MovieSearchPage searchWithFallback(MovieSearchQuery query) {
        try {
            return meilisearchSearchRepository.search(query);
        } catch (MeilisearchUnavailableException exception) {
            log.warn("Meilisearch unavailable; using PostgreSQL search fallback: {}", exception.getMessage());
            return movieSearchRepository.search(query).asFallback();
        }
    }

    private String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    @Override
    @Transactional
    public CatalogMovieResponse getMovieDetail(String slug) {
        Movie movie = movieRepository.findBySlug(slug)
                .filter(Movie::isVisible)
                .orElseThrow(() -> new AppException(ErrorCode.CATALOG_NOT_FOUND));
        List<Episode> episodes = episodeRepository.findByMovieIdAndIsActiveTrueOrderBySortOrderAsc(movie.getId());
        if (episodes.isEmpty()) {
            try {
                log.info("No episodes found for movie {}. Auto-syncing from API...", slug);
                apiSyncService.syncSingleMovieBySlug(slug);
                episodes = episodeRepository.findByMovieIdAndIsActiveTrueOrderBySortOrderAsc(movie.getId());
                // Reload movie details since sync might update them
                movie = movieRepository.findById(movie.getId()).orElse(movie);
            } catch (Exception e) {
                log.error("Failed to auto-sync movie detail for slug: {}", slug, e);
            }
        }
        // Capture movie in a final variable for use in lambdas (movie may be reassigned above)
        final Movie finalMovie = movie;

        // Resolve current user for access control
        UUID currentUserId = getCurrentUserId();
        PremiumType effectivePremiumType = contentAccessService.getEffectivePremiumType(finalMovie);
        int freeEpisodeLimit = contentAccessService.getFreeEpisodeLimit(finalMovie);
        boolean requiresSubscription = effectivePremiumType != PremiumType.FREE;
        Boolean userHasAccess = null;
        if (currentUserId != null) {
            userHasAccess = switch (effectivePremiumType) {
                case VIP, FREEMIUM -> contentAccessService.hasVipAccess(currentUserId);
                case PREMIUM -> contentAccessService.hasPremiumAccess(currentUserId);
                case FREE -> true;
            };
        }

        String firstEpisodeStreamUrl = null;
        List<CatalogServerResponse> serverResponses = new ArrayList<>();
        // Resolve subscription once — avoid N DB hits via canAccessEpisode per episode.
        final boolean subscribed = Boolean.TRUE.equals(userHasAccess);

        if (!episodes.isEmpty()) {
            // 1. Populate the first episode's m3u8Url for quick play (backward compatibility)
            Episode firstEpisode = episodes.get(0);
            boolean firstEpAccessible = switch (effectivePremiumType) {
                case FREE -> true;
                case VIP, PREMIUM -> false;
                case FREEMIUM -> freeEpisodeLimit > 0;
            };
            if (firstEpAccessible && firstEpisode.getSourceM3u8Link() != null) {
                try {
                    firstEpisodeStreamUrl = streamTokenService
                            .generateTokenFromSourceUrl(resolveEpisodeSourceUrl(firstEpisode))
                            .getStreamUrl();
                } catch (Exception e) {
                    log.error("Failed to generate secure stream URL for first episode {}", firstEpisode.getId(), e);
                }
            }

            // 2. Populate the full episodes list grouped by server name, with access control
            Map<String, Integer> logicalIndexes = new LinkedHashMap<>();
            Map<UUID, Integer> episodeIndexes = new HashMap<>();
            for (Episode episode : episodes) {
                String logicalKey = episodeLogicalKey(episode);
                logicalIndexes.putIfAbsent(logicalKey, logicalIndexes.size());
                episodeIndexes.put(episode.getId(), logicalIndexes.get(logicalKey));
            }
            Map<String, List<Episode>> groupedByServer = episodes.stream()
                    .collect(Collectors.groupingBy(
                            ep -> ep.getSourceServerName() != null && !ep.getSourceServerName().isBlank()
                                    ? ep.getSourceServerName() : "Server 1",
                            LinkedHashMap::new,
                            Collectors.toList()
                    ));

            serverResponses = groupedByServer.entrySet().stream()
                    .map(entry -> {
                        List<CatalogEpisodeResponse> items = entry.getValue().stream().map(ep -> {
                            int epIndex = episodeIndexes.get(ep.getId());
                            boolean canAccess = switch (effectivePremiumType) {
                                case FREE -> true;
                                case VIP, PREMIUM -> subscribed;
                                case FREEMIUM -> epIndex < freeEpisodeLimit || subscribed;
                            };

                            boolean freeWithoutSubscription = switch (effectivePremiumType) {
                                case FREE -> true;
                                case VIP, PREMIUM -> false;
                                case FREEMIUM -> epIndex < freeEpisodeLimit;
                            };

                            String epStreamUrl = null;
                            if (freeWithoutSubscription && ep.getSourceM3u8Link() != null) {
                                try {
                                    epStreamUrl = streamTokenService
                                            .generateTokenFromSourceUrl(resolveEpisodeSourceUrl(ep))
                                            .getStreamUrl();
                                } catch (Exception e) {
                                    log.error("Failed to generate secure stream URL for episode {}", ep.getId(), e);
                                }
                            }
                            return new CatalogEpisodeResponse(ep.getId(), ep.getSourceEpisodeName(), ep.getEpisodeSlug(), epStreamUrl, !canAccess);
                        }).toList();
                        return new CatalogServerResponse(entry.getKey(), items);
                    }).toList();
        }

        return toMovieResponse(finalMovie, firstEpisodeStreamUrl, serverResponses,
                effectivePremiumType.name(), freeEpisodeLimit, requiresSubscription, userHasAccess);
    }

    private String episodeLogicalKey(Episode episode) {
        String value = episode.getEpisodeSlug();
        if (value == null || value.isBlank()) {
            value = episode.getSourceEpisodeName();
        }
        return value == null || value.isBlank()
                ? episode.getId().toString()
                : value.trim().toLowerCase(Locale.ROOT);
    }

    private String resolveEpisodeSourceUrl(Episode episode) {
        if (episode.getProviderPublicId() != null && !episode.getProviderPublicId().isBlank()
                && episode.getProviderVersion() != null) {
            try {
                return cloudinaryMediaService.createSignedEpisodeHlsUrl(
                        episode.getProviderPublicId(),
                        episode.getProviderVersion(),
                        episode.getDeliveryMaxHeight()
                );
            } catch (Exception error) {
                log.warn("Failed to regenerate Cloudinary HLS URL for catalog episode {}", episode.getId(), error);
            }
        }
        return episode.getSourceM3u8Link();
    }


    @Override
    public CatalogMovieListResponse getRelatedMovies(String slug, int limit) {
        Movie sourceMovie = movieRepository.findBySlug(slug)
                .filter(Movie::isVisible)
                .orElseThrow(() -> new AppException(ErrorCode.CATALOG_NOT_FOUND));

        Set<String> categorySlugs = sourceMovie.getCategories().stream()
                .map(MovieCategory::getSlug)
                .collect(LinkedHashSet::new, Set::add, Set::addAll);

        Set<Movie> relatedMovies = new LinkedHashSet<>();

        if (!categorySlugs.isEmpty()) {
            Page<Movie> relatedByCategory =
                    movieRepository.findDistinctByCategoriesSlugInAndSlugNotAndIsVisibleTrueOrderByPopularityScoreDescReleaseRankDesc(
                            categorySlugs,
                            slug,
                            pageRequest(1, limit)
                    );
            relatedMovies.addAll(relatedByCategory.getContent());
        }

        if (relatedMovies.size() < limit && !sourceMovie.getCountries().isEmpty()) {
            String countrySlug = sourceMovie.getCountries().iterator().next().getSlug();
            Page<Movie> sameCountry = movieRepository.findByCountriesSlugAndIsVisibleTrueOrderByPopularityScoreDescReleaseRankDesc(
                    countrySlug,
                    pageRequest(1, limit + 1)
            );
            sameCountry.getContent().stream()
                    .filter(movie -> !movie.getSlug().equals(slug))
                    .forEach(relatedMovies::add);
        }

        if (relatedMovies.size() < limit) {
            Page<Movie> trending = movieRepository.findAllByIsVisibleTrueOrderByPopularityScoreDescReleaseRankDesc(pageRequest(1, limit + 1));
            trending.getContent().stream()
                    .filter(movie -> !movie.getSlug().equals(slug))
                    .forEach(relatedMovies::add);
        }

        List<CatalogMovieResponse> items = relatedMovies.stream()
                .limit(Math.max(1, limit))
                .map(this::toMovieResponse)
                .toList();

        return new CatalogMovieListResponse("Phim lien quan", items);
    }

    @Override
    public List<CatalogCategoryResponse> getCategories() {
        return movieCategoryRepository.findAllByOrderByNameAsc().stream()
                .map(category -> new CatalogCategoryResponse(
                        category.getId().toString(),
                        category.getName(),
                        category.getSlug(),
                        movieRepository.countByCategorySlug(category.getSlug())
                ))
                .sorted(Comparator.comparingLong(CatalogCategoryResponse::movieCount).reversed())
                .toList();
    }

    private PageRequest pageRequest(int page, int limit) {
        int normalizedPage = Math.max(1, page) - 1;
        int normalizedLimit = Math.min(Math.max(limit, 1), 48);
        return PageRequest.of(normalizedPage, normalizedLimit);
    }

    private CatalogPaginationResponse toPagination(Page<Movie> page) {
        return new CatalogPaginationResponse(
                page.getTotalElements(),
                page.getSize(),
                page.getNumber() + 1,
                page.getTotalPages()
        );
    }

    private CatalogMovieResponse toMovieResponse(Movie movie) {
        PremiumType pt = contentAccessService.getEffectivePremiumType(movie);
        return toMovieResponse(movie, null, null,
                pt.name(), contentAccessService.getFreeEpisodeLimit(movie),
                pt != PremiumType.FREE, null);
    }

    private CatalogMovieResponse toMovieResponse(Movie movie, String m3u8Url, List<CatalogServerResponse> episodes,
                                                  String premiumType, Integer freeEpisodeLimit,
                                                  boolean requiresSubscription, Boolean userHasAccess) {
        List<CatalogMovieTaxonomyResponse> categories = movie.getCategories().stream()
                .map(this::toTaxonomyResponse)
                .toList();
        List<CatalogMovieTaxonomyResponse> countries = movie.getCountries().stream()
                .map(this::toTaxonomyResponse)
                .toList();

        return new CatalogMovieResponse(
                movie.getId(),
                movie.getSlug(),
                movie.getDisplayTitle(),
                movie.getOriginName(),
                movie.getDisplayDescription(),
                movie.getDisplayPoster(),
                movie.getThumbUrl(),
                movie.getTrailerUrl(),
                movie.getReleaseYear(),
                movie.getEpisodeCurrent(),
                movie.getEpisodeTotal(),
                movie.getQuality(),
                movie.getLang(),
                movie.getTime(),
                categories,
                countries,
                splitCreditNames(movie.getActor()),
                splitCreditNames(movie.getDirector()),
                new CatalogMovieTmdbResponse(
                        movie.getTmdbType(),
                        movie.getTmdbVoteAverage(),
                        movie.getTmdbVoteCount(),
                        movie.getTmdbVoteAverage(),
                        movie.getTmdbVoteCount()
                ),
                m3u8Url,
                episodes,
                premiumType,
                freeEpisodeLimit,
                requiresSubscription,
                userHasAccess,
                movie.getRelatedMovieSlug()
        );
    }

    private List<String> splitCreditNames(String names) {
        if (names == null || names.isBlank()) {
            return List.of();
        }
        return Arrays.stream(names.split(","))
                .map(String::trim)
                .filter(name -> !name.isBlank())
                .distinct()
                .toList();
    }

    /**
     * Extract current user's account ID from the JWT security context.
     * Returns null for anonymous/unauthenticated requests.
     */
    private UUID getCurrentUserId() {
        try {
            Authentication auth = SecurityContextHolder.getContext().getAuthentication();
            if (auth != null && auth.getPrincipal() instanceof Jwt jwt) {
                String sub = jwt.getSubject();
                return sub != null ? UUID.fromString(sub) : null;
            }
        } catch (Exception e) {
            log.debug("Could not extract user ID from security context", e);
        }
        return null;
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

    private boolean matchesMovieType(String keyword, String type) {
        String normalized = normalizeSearchKeyword(keyword);
        if (normalized.isBlank()) {
            return false;
        }

        return switch (type) {
            case "movie" -> Set.of("movie", "movies", "phimle", "phiml", "phimsingle", "single").contains(normalized);
            case "series" -> Set.of("series", "tvseries", "tvshow", "phimbo", "phimb", "show").contains(normalized);
            default -> false;
        };
    }

    private String normalizeSearchKeyword(String keyword) {
        return Normalizer.normalize(keyword == null ? "" : keyword, Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "")
                .replace("đ", "d")
                .replace("Đ", "D")
                .toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "")
                .trim();
    }

    /**
     * Map a frontend "list type" (phim-le / phim-bo / tv-shows / single / series)
     * onto the stored {@code tmdbType} value ("movie" / "tv"). Returns null when no
     * type filter should be applied (e.g. unknown or category-style slugs).
     */
    private String mapToTmdbType(String type) {
        if (type == null || type.isBlank()) {
            return null;
        }
        return switch (type.trim().toLowerCase(Locale.ROOT)) {
            case "single", "movie", "phim-le", "phimle" -> "movie";
            case "series", "tv", "phim-bo", "phimbo", "tv-shows", "tvshows" -> "tv";
            default -> null;
        };
    }

    /** Local seed uses "anime"; KKPhim historically uses "hoat-hinh". Treat both as one bucket. */
    private List<String> expandCategoryAliases(String categorySlug) {
        if (categorySlug == null || categorySlug.isBlank()) {
            return List.of();
        }
        String normalized = categorySlug.trim().toLowerCase(Locale.ROOT);
        if ("anime".equals(normalized) || "hoat-hinh".equals(normalized)) {
            return List.of("anime", "hoat-hinh");
        }
        return List.of(normalized);
    }

    @Override
    public List<CatalogMovieTaxonomyResponse> getCountries() {
        return movieCountryRepository.findAllByOrderByNameAsc().stream()
                .map(this::toTaxonomyResponse)
                .toList();
    }
}
