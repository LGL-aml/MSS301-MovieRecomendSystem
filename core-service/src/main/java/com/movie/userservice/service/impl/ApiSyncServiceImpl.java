package com.movie.userservice.service.impl;

import com.movie.userservice.client.KkPhimApiClient;
import com.movie.userservice.client.dto.*;
import com.movie.userservice.entity.*;
import com.movie.userservice.enums.NotificationType;
import com.movie.userservice.enums.ContentLifecycleStatus;
import com.movie.userservice.enums.MovieSyncStatus;
import com.movie.userservice.enums.SyncItemOutcome;
import com.movie.userservice.enums.SyncStatus;
import com.movie.userservice.repository.*;
import com.movie.userservice.service.ApiSyncService;
import com.movie.userservice.service.NotificationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;

import java.time.LocalDateTime;
import java.util.*;

@Service
@RequiredArgsConstructor
@Slf4j
public class ApiSyncServiceImpl implements ApiSyncService {

    private final ApiSyncRunRepository syncRunRepository;
    private final ApiSourceRepository apiSourceRepository;
    private final ApiSyncErrorRepository syncErrorRepository;
    private final ApiSyncItemResultRepository syncItemResultRepository;
    private final SourceMovieMappingRepository mappingRepository;
    private final MovieRepository movieRepository;
    private final MovieCategoryRepository categoryRepository;
    private final MovieCountryRepository countryRepository;
    private final EpisodeRepository episodeRepository;
    private final WatchlistRepository watchlistRepository;
    private final NotificationService notificationService;
    private final KkPhimApiClient apiClient;
    private final MeterRegistry meterRegistry;

    @Override
    @Async("apiSyncExecutor")
    public void executeSyncAsync(UUID syncRunId, Boolean fetchDetails) {
        log.info("Starting sync run: {}", syncRunId);
        ApiSyncRun run = syncRunRepository.findById(syncRunId).orElse(null);
        if (run == null) return;
        
        ApiSource source = apiSourceRepository.findById(run.getSourceId()).orElse(null);
        if (source == null || !source.isEnabled()) {
            run.setStatus(SyncStatus.FAILED);
            run.setErrorSummary("Source is disabled or not found");
            run.setFinishedAt(LocalDateTime.now());
            syncRunRepository.save(run);
            return;
        }
        Timer.Sample durationSample = Timer.start(meterRegistry);

        run.setStatus(SyncStatus.RUNNING);
        run.setStartedAt(LocalDateTime.now());
        syncRunRepository.save(run);

        try {
            int currentPage = run.getPageFrom() != null ? run.getPageFrom() : 1;
            int endPage = run.getPageTo() != null ? run.getPageTo() : Integer.MAX_VALUE;
            boolean hasMore = true;

            List<String> excludedSlugs = source.getExcludedCategorySlugs() != null 
                ? Arrays.asList(source.getExcludedCategorySlugs().split(",")) 
                : new ArrayList<>();

            while (currentPage <= endPage && hasMore) {
                SyncStatus persistedStatus = syncRunRepository.findById(syncRunId)
                        .map(ApiSyncRun::getStatus)
                        .orElse(SyncStatus.CANCELLED);
                if (persistedStatus == SyncStatus.CANCELLED) {
                    run.setStatus(SyncStatus.CANCELLED);
                    run.setErrorSummary("Cancelled by administrator");
                    break;
                }
                log.info("Syncing page {} for source {}", currentPage, source.getCode());
                run.setCurrentPage(currentPage);
                syncRunRepository.save(run);

                KkPhimLatestResponse pageData = apiClient.getLatestMovies(source, currentPage);
                
                if (pageData == null || !pageData.isStatus() || pageData.getItems() == null || pageData.getItems().isEmpty()) {
                    hasMore = false;
                    continue;
                }
                
                if (run.getTotalPages() == null && pageData.getPagination() != null) {
                    run.setTotalPages(pageData.getPagination().getTotalPages());
                }

                for (KkPhimMovieDto item : pageData.getItems()) {
                    run.setItemsReceived(run.getItemsReceived() + 1);
                    
                    try {
                        processMovieItem(source, run, item, excludedSlugs, fetchDetails);
                    } catch (Exception e) {
                        log.error("Failed to process movie {}", item.getSlug(), e);
                        run.setItemsFailed(run.getItemsFailed() + 1);
                        saveSyncError(run.getId(), source.getId(), item.getId(), item.getSlug(), currentPage, e.getMessage());
                    }
                    
                    run.setItemsProcessed(run.getItemsProcessed() + 1);
                    
                    // Periodic save every 50 items
                    if (run.getItemsProcessed() % 50 == 0) {
                        syncRunRepository.save(run);
                    }
                }

                if (pageData.getPagination() != null && currentPage >= pageData.getPagination().getTotalPages()) {
                    hasMore = false;
                }
                currentPage++;
                syncRunRepository.save(run);
            }

            if (run.getStatus() != SyncStatus.CANCELLED) {
                source.setLastSuccessfulSyncAt(LocalDateTime.now());
                source.setLastErrorMessage(null);
                apiSourceRepository.save(source);
                run.setStatus(run.getItemsFailed() > 0 ? SyncStatus.PARTIAL_SUCCESS : SyncStatus.SUCCESS);
            }
            
        } catch (Exception e) {
            log.error("Fatal error in sync run {}", syncRunId, e);
            run.setStatus(SyncStatus.FAILED);
            run.setErrorSummary(e.getMessage());
            
            source.setLastFailedSyncAt(LocalDateTime.now());
            source.setLastErrorMessage(e.getMessage());
            apiSourceRepository.save(source);
        } finally {
            if (run.getFinishedAt() == null) {
                run.setFinishedAt(LocalDateTime.now());
            }
            syncRunRepository.save(run);
            durationSample.stop(Timer.builder("lauphim.api.sync.duration")
                    .description("End-to-end API source sync duration")
                    .tag("source", source == null ? "unknown" : source.getCode())
                    .tag("status", run.getStatus() == null ? "UNKNOWN" : run.getStatus().name())
                    .register(meterRegistry));
            Counter.builder("lauphim.api.sync.items")
                    .tag("source", source == null ? "unknown" : source.getCode())
                    .tag("outcome", "processed")
                    .register(meterRegistry)
                    .increment(run.getItemsProcessed() == null ? 0 : run.getItemsProcessed());
            Counter.builder("lauphim.api.sync.items")
                    .tag("source", source == null ? "unknown" : source.getCode())
                    .tag("outcome", "failed")
                    .register(meterRegistry)
                    .increment(run.getItemsFailed() == null ? 0 : run.getItemsFailed());
            log.info("Finished sync run: {}. Status: {}", syncRunId, run.getStatus());
        }
    }

    @Override
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.REQUIRES_NEW)
    public void syncSingleMovieBySlug(String slug) {
        ApiSource source = apiSourceRepository.findByCode("KKPHIM").orElseThrow(() -> new RuntimeException("KKPHIM source not found"));
        KkPhimDetailResponse detailResp = apiClient.getMovieDetail(source, slug);
        if (detailResp == null || !detailResp.isStatus() || detailResp.getMovie() == null) {
            throw new RuntimeException("Cannot fetch movie details for slug: " + slug);
        }
        
        KkPhimMovieDto dummyItem = new KkPhimMovieDto();
        dummyItem.setSlug(slug);
        dummyItem.setId(detailResp.getMovie().getId() != null ? detailResp.getMovie().getId() : slug); // Fallback to slug if externalId is missing

        ApiSyncRun dummyRun = new ApiSyncRun();
        dummyRun.setItemsSkipped(0);
        dummyRun.setItemsCreated(0);
        dummyRun.setItemsUpdated(0);
        dummyRun.setItemsUnchanged(0);

        List<String> excludedSlugs = source.getExcludedCategorySlugs() != null 
                ? java.util.Arrays.asList(source.getExcludedCategorySlugs().split(",")) 
                : new ArrayList<>();

        processMovieItem(source, dummyRun, dummyItem, excludedSlugs, true);
    }

    protected void processMovieItem(ApiSource source, ApiSyncRun run, KkPhimMovieDto item, List<String> excludedSlugs, Boolean fetchDetails) {
        String slug = item.getSlug();
        String externalId = item.getId();
        
        // KKPhim may change or omit its external id while retaining the same slug. The
        // database treats both identifiers as unique, so fall back to the slug before
        // creating a mapping. Without this lookup a re-sync attempts a second insert
        // for an existing (source_id, source_slug) pair.
        Optional<SourceMovieMapping> mappingOpt = mappingRepository
                .findBySourceIdAndExternalId(source.getId(), externalId)
                .or(() -> mappingRepository.findBySourceIdAndSourceSlug(source.getId(), slug));
        
        String newHash = item.getModified() != null ? item.getModified().getTime() : "";
        if (mappingOpt.isPresent()) {
            SourceMovieMapping mapping = mappingOpt.get();
            if (mapping.getPayloadHash() != null && mapping.getPayloadHash().equals(newHash)) {
                run.setItemsUnchanged(run.getItemsUnchanged() + 1);
                return;
            }
        }
        
        if (!Boolean.TRUE.equals(fetchDetails)) {
            run.setItemsSkipped(run.getItemsSkipped() + 1);
            return;
        }

        // Fetch details
        KkPhimDetailResponse detailResp = apiClient.getMovieDetail(source, slug);
        if (detailResp == null || !detailResp.isStatus() || detailResp.getMovie() == null) {
            throw new RuntimeException("Cannot fetch movie details for slug: " + slug);
        }
        
        KkPhimMovieDetailDto detail = detailResp.getMovie();
        
        // Check exclusion
        if (detail.getCategory() != null) {
            boolean excluded = detail.getCategory().stream().anyMatch(c -> excludedSlugs.contains(c.getSlug()));
            if (excluded) {
                run.setItemsSkipped(run.getItemsSkipped() + 1);
                return;
            }
        }

        Movie movie;
        boolean isNew = false;
        
        if (mappingOpt.isPresent()) {
            movie = movieRepository.findById(mappingOpt.get().getMovieId()).orElse(null);
            if (movie == null) {
                movie = new Movie();
                isNew = true;
            }
        } else {
            movie = movieRepository.findBySlug(slug).orElse(new Movie());
            isNew = movie.getId() == null;
        }
        
        // Map fields
        movie.setSlug(slug);
        movie.setName(detail.getName());
        movie.setOriginName(detail.getOriginName());
        movie.setContent(detail.getContent());
        movie.setPosterUrl(detail.getPosterUrl());
        movie.setThumbUrl(detail.getThumbUrl());
        movie.setTrailerUrl(detail.getTrailerUrl());
        movie.setReleaseYear(detail.getYear());
        movie.setTime(detail.getTime());
        movie.setEpisodeCurrent(detail.getEpisodeCurrent());
        movie.setEpisodeTotal(detail.getEpisodeTotal());
        movie.setQuality(detail.getQuality());
        movie.setLang(detail.getLang());
        movie.setActor(joinNames(detail.getActor()));
        movie.setDirector(joinNames(detail.getDirector()));
        movie.setPopularityScore(isNew ? 0 : movie.getPopularityScore());
        movie.setReleaseRank(isNew ? 0 : movie.getReleaseRank());
        movie.setExternalId(externalId);
        movie.setSyncStatus(MovieSyncStatus.HEALTHY);
        movie.setLastSyncAt(LocalDateTime.now());
        movie.setLastSyncError(null);
        if (isNew) {
            movie.setVisible(false);
            movie.setLifecycleStatus(ContentLifecycleStatus.DRAFT);
        }
        
        if (detail.getTmdb() != null) {
            movie.setTmdbType(detail.getTmdb().getType());
            movie.setTmdbId(detail.getTmdb().getId());
            movie.setTmdbVoteAverage(detail.getTmdb().getVoteAverage());
            movie.setTmdbVoteCount(detail.getTmdb().getVoteCount());
        }
        
        // Map Categories (normalize KKPhim "hoat-hinh" onto local "anime" seed slug)
        Set<MovieCategory> categories = new LinkedHashSet<>();
        Set<String> categorySlugsSeen = new HashSet<>();
        if (detail.getCategory() != null) {
            for (KkPhimTaxonomyDto catDto : detail.getCategory()) {
                String categorySlug = normalizeCategorySlug(catDto.getSlug());
                // Repository calls return detached instances because a full page sync is not one
                // transaction. Deduplicate on the stable key before building the many-to-many set.
                if (!categorySlugsSeen.add(categorySlug)) {
                    continue;
                }
                String categoryName = "anime".equals(categorySlug) && "hoat-hinh".equals(catDto.getSlug())
                        ? "Anime"
                        : catDto.getName();
                MovieCategory cat = categoryRepository.findBySlug(categorySlug).orElseGet(() -> {
                    MovieCategory newCat = new MovieCategory();
                    newCat.setSlug(categorySlug);
                    newCat.setName(categoryName);
                    return categoryRepository.save(newCat);
                });
                categories.add(cat);
            }
        }
        movie.setCategories(categories);
        
        // Map Countries
        Set<MovieCountry> countries = new LinkedHashSet<>();
        Set<String> countrySlugsSeen = new HashSet<>();
        if (detail.getCountry() != null) {
            for (KkPhimTaxonomyDto countDto : detail.getCountry()) {
                if (!countrySlugsSeen.add(countDto.getSlug())) {
                    continue;
                }
                MovieCountry count = countryRepository.findBySlug(countDto.getSlug()).orElseGet(() -> {
                    MovieCountry newCount = new MovieCountry();
                    newCount.setSlug(countDto.getSlug());
                    newCount.setName(countDto.getName());
                    return countryRepository.save(newCount);
                });
                countries.add(count);
            }
        }
        movie.setCountries(countries);

        movie = movieRepository.save(movie);
        
        // Map Episodes — only replace when the provider returns at least one episode.
        // An empty/non-null episodes array must not wipe playable rows already in DB.
        boolean newLogicalEpisodes = false;
        if (detailResp.getEpisodes() != null && hasEpisodePayload(detailResp.getEpisodes())) {
            List<Episode> existingEpisodes = episodeRepository.findByMovieIdOrderBySortOrderAsc(movie.getId());
            Map<String, Episode> existingBySourceKey = new HashMap<>();
            Set<String> existingLogicalKeys = new HashSet<>();
            for (Episode existing : existingEpisodes) {
                existingBySourceKey.put(episodeSourceKey(
                        existing.getSourceServerName(), existing.getEpisodeSlug(), existing.getSourceEpisodeName()), existing);
                existingLogicalKeys.add(episodeLogicalKey(existing.getEpisodeSlug(), existing.getSourceEpisodeName()));
                existing.setActive(false);
            }

            Set<String> receivedSourceKeys = new HashSet<>();
            int order = 1;
            for (KkPhimEpisodeServerDto server : detailResp.getEpisodes()) {
                if (server.getServerData() == null) {
                    continue;
                }
                for (KkPhimEpisodeDto epDto : server.getServerData()) {
                    String sourceKey = episodeSourceKey(server.getServerName(), epDto.getSlug(), epDto.getName());
                    if (!receivedSourceKeys.add(sourceKey)) {
                        continue;
                    }
                    Episode episode = existingBySourceKey.getOrDefault(sourceKey, new Episode());
                    episode.setMovieId(movie.getId());
                    episode.setSourceServerName(server.getServerName());
                    episode.setSourceEpisodeName(epDto.getName());
                    episode.setEpisodeSlug(epDto.getSlug());
                    episode.setEpisodeFilename(epDto.getFilename());
                    episode.setSourceLink(epDto.getLinkEmbed());
                    episode.setSourceM3u8Link(epDto.getLinkM3u8());
                    episode.setSortOrder(order++);
                    episode.setActive(true);
                    episodeRepository.save(episode);
                    if (!existingLogicalKeys.contains(episodeLogicalKey(epDto.getSlug(), epDto.getName()))) {
                        newLogicalEpisodes = true;
                    }
                }
            }
            existingEpisodes.stream()
                    .filter(episode -> !receivedSourceKeys.contains(episodeSourceKey(
                            episode.getSourceServerName(), episode.getEpisodeSlug(), episode.getSourceEpisodeName())))
                    .forEach(episodeRepository::save);
        }

        // Upsert Mapping
        SourceMovieMapping mapping = mappingOpt.orElse(new SourceMovieMapping());
        mapping.setSourceId(source.getId());
        mapping.setMovieId(movie.getId());
        mapping.setExternalId(externalId);
        mapping.setSourceSlug(slug);
        mapping.setPayloadHash(newHash);
        mapping.setLastSyncedAt(LocalDateTime.now());
        mappingRepository.save(mapping);
        
        if (isNew) {
            run.setItemsCreated(run.getItemsCreated() + 1);
            saveSyncItemResult(run, source, movie, externalId, SyncItemOutcome.CREATED);
        } else {
            run.setItemsUpdated(run.getItemsUpdated() + 1);
            saveSyncItemResult(run, source, movie, externalId, SyncItemOutcome.UPDATED);
            if (newLogicalEpisodes) {
                notifyWatchlistFollowers(movie);
            }
        }
    }

    private String episodeSourceKey(String serverName, String slug, String episodeName) {
        return normalizeEpisodeKey(serverName) + "|" + episodeLogicalKey(slug, episodeName);
    }

    private String episodeLogicalKey(String slug, String episodeName) {
        String value = slug == null || slug.isBlank() ? episodeName : slug;
        return normalizeEpisodeKey(value);
    }

    private String normalizeEpisodeKey(String value) {
        return value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
    }

    /** Notify users who have this movie in their watchlist that new episodes arrived. Fail-soft. */
    private void notifyWatchlistFollowers(Movie movie) {
        try {
            List<UUID> followers = watchlistRepository.findAccountIdsByMovieId(movie.getId());
            if (followers.isEmpty()) {
                return;
            }
            String episodeInfo = movie.getEpisodeCurrent() != null && !movie.getEpisodeCurrent().isBlank()
                    ? " (" + movie.getEpisodeCurrent() + ")"
                    : "";
            for (UUID accountId : followers) {
                notificationService.create(accountId, NotificationType.SYSTEM,
                        "Phim vừa cập nhật tập mới",
                        movie.getDisplayTitle() + episodeInfo
                                + " trong danh sách của bạn vừa được cập nhật. Xem ngay!",
                        "/phim/" + movie.getSlug());
            }
        } catch (Exception e) {
            log.warn("Failed to notify watchlist followers for movie {}: {}", movie.getSlug(), e.getMessage());
        }
    }

    /** Join a provider's actor/director name list into a searchable, comma-separated string. */
    private String joinNames(java.util.List<String> names) {
        if (names == null) {
            return null;
        }
        java.util.List<String> cleaned = names.stream()
                .filter(name -> name != null && !name.isBlank())
                .map(String::trim)
                .toList();
        return cleaned.isEmpty() ? null : String.join(", ", cleaned);
    }

    /** Map KKPhim animation slug onto the local catalog's "anime" category. */
    private String normalizeCategorySlug(String slug) {
        if (slug == null) {
            return null;
        }
        return "hoat-hinh".equals(slug) ? "anime" : slug;
    }

    private boolean hasEpisodePayload(java.util.List<KkPhimEpisodeServerDto> episodes) {
        return episodes.stream()
                .anyMatch(server -> server.getServerData() != null && !server.getServerData().isEmpty());
    }

    private void saveSyncError(UUID runId, UUID sourceId, String externalId, String slug, int page, String msg) {
        ApiSyncError error = new ApiSyncError();
        error.setSyncRunId(runId);
        error.setSourceId(sourceId);
        error.setExternalId(externalId);
        error.setMovieSlug(slug);
        error.setPageNumber(page);
        error.setErrorMessage(msg);
        syncErrorRepository.save(error);
    }

    private void saveSyncItemResult(ApiSyncRun run, ApiSource source, Movie movie,
                                    String externalId, SyncItemOutcome outcome) {
        // A direct single-movie refresh uses an in-memory run and is not part of an admin sync history.
        if (run.getId() == null) {
            return;
        }
        ApiSyncItemResult result = ApiSyncItemResult.builder()
                .syncRunId(run.getId())
                .sourceId(source.getId())
                .movieId(movie.getId())
                .externalId(externalId)
                .movieSlug(movie.getSlug())
                .movieName(movie.getDisplayTitle())
                .outcome(outcome)
                .pageNumber(run.getCurrentPage())
                .build();
        syncItemResultRepository.save(result);
    }
}
