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
import com.movie.userservice.util.JwtUserContext;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
@RequiredArgsConstructor
public class WatchlistServiceImpl implements WatchlistService {

    private final WatchlistRepository watchlistRepository;
    private final MovieRepository movieRepository;
    private final WatchlistMapper watchlistMapper;
    private final RecommendationEventPublisher eventPublisher;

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
    public WatchlistResponse removeFromWatchlist(UUID movieId) {
        UUID accountId = JwtUserContext.getCurrentAccountId();

        Watchlist watchlist = watchlistRepository.findByAccountIdAndMovieId(accountId, movieId)
                .orElseThrow(() -> new AppException(ErrorCode.WATCHLIST_NOT_FOUND));

        watchlistRepository.delete(watchlist);
        eventPublisher.publish(accountId, watchlist.getMovie().getSlug(), "unfavorite");
        return watchlistMapper.toResponse(watchlist);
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
    public long getWatchlistCount() {
        UUID accountId = JwtUserContext.getCurrentAccountId();
        return watchlistRepository.countByAccountId(accountId);
    }
}
