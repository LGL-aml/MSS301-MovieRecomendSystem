package com.movie.userservice.service;

import com.movie.userservice.dto.response.WatchlistResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.UUID;

public interface WatchlistService {

    WatchlistResponse addToWatchlist(UUID movieId);

    WatchlistResponse removeFromWatchlist(UUID movieId);

    Page<WatchlistResponse> getMyWatchlist(Pageable pageable);

    boolean isInWatchlist(UUID movieId);

    long getWatchlistCount();
}
