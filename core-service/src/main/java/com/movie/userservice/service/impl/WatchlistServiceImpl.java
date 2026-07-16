package com.movie.userservice.service.impl;

import com.movie.userservice.dto.response.WatchlistResponse;
import com.movie.userservice.entity.Movie;
import com.movie.userservice.entity.Watchlist;
import com.movie.userservice.exception.AppException;
import com.movie.userservice.exception.ErrorCode;
import com.movie.userservice.mapper.WatchlistMapper;
import com.movie.userservice.repository.MovieRepository;
import com.movie.userservice.repository.WatchlistRepository;
import com.movie.userservice.service.WatchlistService;
import com.movie.userservice.service.RecommendationEventPublisher;
import com.movie.userservice.service.ApiSyncService;
import com.movie.userservice.util.JwtUserContext;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class WatchlistServiceImpl implements WatchlistService {

    private final WatchlistRepository watchlistRepository;
    private final MovieRepository movieRepository;
    private final WatchlistMapper watchlistMapper;
    private final RecommendationEventPublisher eventPublisher;
    private final ApiSyncService apiSyncService;

    @Override
    @Transactional
    public WatchlistResponse addToWatchlist(UUID movieId) {
        UUID accountId = JwtUserContext.getCurrentAccountId();

        Movie movie = movieRepository.findById(movieId)
                .orElseThrow(() -> new AppException(ErrorCode.MOVIE_NOT_FOUND));

        if (watchlistRepository.existsByAccountIdAndMovieId(accountId, movieId)) {
            throw new AppException(ErrorCode.WATCHLIST_ALREADY_EXISTS);
        }

        Watchlist watchlist = Watchlist.builder()
                .accountId(accountId)
                .movie(movie)
                .build();

        Watchlist saved = watchlistRepository.save(watchlist);
        eventPublisher.publish(accountId, movie.getSlug(), "favorite");
        return watchlistMapper.toResponse(saved);
    }

    @Override
    @Transactional
    public WatchlistResponse addToWatchlistBySlug(String movieSlug) {
        Movie movie = findOrSyncMovie(movieSlug);
        return addToWatchlist(movie.getId());
    }

    @Override
    @Transactional
    public WatchlistResponse removeFromWatchlist(UUID movieId) {
        UUID accountId = JwtUserContext.getCurrentAccountId();

        Watchlist watchlist = watchlistRepository.findByAccountIdAndMovieId(accountId, movieId)
                .orElseThrow(() -> new AppException(ErrorCode.WATCHLIST_NOT_FOUND));

        watchlistRepository.delete(watchlist);
        eventPublisher.publish(accountId, watchlist.getMovie().getSlug(), "unfavorite");
        return watchlistMapper.toResponse(watchlist);
    }

    @Override
    @Transactional
    public WatchlistResponse removeFromWatchlistBySlug(String movieSlug) {
        Movie movie = findMovieBySlug(movieSlug, ErrorCode.WATCHLIST_NOT_FOUND);
        return removeFromWatchlist(movie.getId());
    }

    @Override
    @Transactional(readOnly = true)
    public Page<WatchlistResponse> getMyWatchlist(Pageable pageable) {
        UUID accountId = JwtUserContext.getCurrentAccountId();
        return watchlistRepository.findByAccountIdOrderByAddedAtDesc(accountId, pageable)
                .map(watchlistMapper::toResponse);
    }

    @Override
    @Transactional(readOnly = true)
    public boolean isInWatchlist(UUID movieId) {
        UUID accountId = JwtUserContext.getCurrentAccountId();
        return watchlistRepository.existsByAccountIdAndMovieId(accountId, movieId);
    }

    @Override
    @Transactional(readOnly = true)
    public boolean isInWatchlistBySlug(String movieSlug) {
        UUID accountId = JwtUserContext.getCurrentAccountId();
        return movieRepository.findBySlug(normalizeSlug(movieSlug))
                .map(movie -> watchlistRepository.existsByAccountIdAndMovieId(accountId, movie.getId()))
                .orElse(false);
    }

    @Override
    @Transactional(readOnly = true)
    public long getWatchlistCount() {
        UUID accountId = JwtUserContext.getCurrentAccountId();
        return watchlistRepository.countByAccountId(accountId);
    }

    private Movie findOrSyncMovie(String movieSlug) {
        String normalizedSlug = normalizeSlug(movieSlug);
        Movie existing = movieRepository.findBySlug(normalizedSlug).orElse(null);
        if (existing != null) {
            return existing;
        }

        try {
            apiSyncService.syncSingleMovieBySlug(normalizedSlug);
        } catch (RuntimeException exception) {
            // Another request may have completed the same import concurrently.
            Movie concurrentlyImported = movieRepository.findBySlug(normalizedSlug).orElse(null);
            if (concurrentlyImported != null) {
                return concurrentlyImported;
            }
            log.warn("Could not import movie {} before adding it to watchlist", normalizedSlug, exception);
            throw new AppException(ErrorCode.MOVIE_NOT_FOUND);
        }

        return findMovieBySlug(normalizedSlug, ErrorCode.MOVIE_NOT_FOUND);
    }

    private Movie findMovieBySlug(String movieSlug, ErrorCode errorCode) {
        return movieRepository.findBySlug(normalizeSlug(movieSlug))
                .orElseThrow(() -> new AppException(errorCode));
    }

    private String normalizeSlug(String movieSlug) {
        if (movieSlug == null || movieSlug.isBlank()) {
            throw new AppException(ErrorCode.MOVIE_NOT_FOUND);
        }
        return movieSlug.trim();
    }
}
