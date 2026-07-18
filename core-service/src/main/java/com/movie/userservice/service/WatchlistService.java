package com.movie.userservice.service;

import com.movie.userservice.dto.response.WatchlistResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.UUID;

public interface WatchlistService {

    WatchlistResponse addToWatchlist(UUID movieId);

    WatchlistResponse addToWatchlistBySlug(String movieSlug);

    WatchlistResponse removeFromWatchlist(UUID movieId);

    WatchlistResponse removeFromWatchlistBySlug(String movieSlug);

    Page<WatchlistResponse> getMyWatchlist(Pageable pageable);

    boolean isInWatchlist(UUID movieId);

    boolean isInWatchlistBySlug(String movieSlug);

    long getWatchlistCount();
}
