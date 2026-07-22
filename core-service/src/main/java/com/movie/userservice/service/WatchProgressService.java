package com.movie.userservice.service;

import com.movie.userservice.dto.request.WatchProgressUpdateRequest;
import com.movie.userservice.dto.response.ContinueWatchingItemResponse;
import com.movie.userservice.dto.response.WatchProgressResponse;

import java.util.List;
import java.util.Optional;

public interface WatchProgressService {

    WatchProgressResponse save(String movieSlug, WatchProgressUpdateRequest request);

    Optional<WatchProgressResponse> getResume(String movieSlug, String episodeSlug);

    List<ContinueWatchingItemResponse> getContinueWatching(int limit);
}
