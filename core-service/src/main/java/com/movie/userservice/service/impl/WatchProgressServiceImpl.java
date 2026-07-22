package com.movie.userservice.service.impl;

import com.movie.userservice.dto.request.WatchProgressUpdateRequest;
import com.movie.userservice.dto.response.ContinueWatchingItemResponse;
import com.movie.userservice.dto.response.WatchProgressResponse;
import com.movie.userservice.entity.Episode;
import com.movie.userservice.entity.Movie;
import com.movie.userservice.entity.MovieCategory;
import com.movie.userservice.entity.WatchProgress;
import com.movie.userservice.exception.AppException;
import com.movie.userservice.exception.ErrorCode;
import com.movie.userservice.repository.EpisodeRepository;
import com.movie.userservice.repository.MovieRepository;
import com.movie.userservice.repository.WatchProgressRepository;
import com.movie.userservice.service.RecommendationEventPublisher;
import com.movie.userservice.service.WatchProgressService;
import com.movie.userservice.util.JwtUserContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class WatchProgressServiceImpl implements WatchProgressService {

    private final WatchProgressRepository watchProgressRepository;
    private final MovieRepository movieRepository;
    private final EpisodeRepository episodeRepository;
    private final RecommendationEventPublisher eventPublisher;

    @Override
    @Transactional
    public WatchProgressResponse save(String movieSlug, WatchProgressUpdateRequest request) {
        UUID accountId = JwtUserContext.getCurrentAccountId();
        Movie movie = findMovie(movieSlug);
        WatchProgress progress = watchProgressRepository
                .findByAccountIdAndMovieIdAndEpisodeSlug(accountId, movie.getId(), request.episodeSlug())
                .orElseGet(() -> WatchProgress.builder()
                        .accountId(accountId)
                        .movieId(movie.getId())
                        .episodeSlug(request.episodeSlug())
                        .build());

        double duration = request.durationSeconds();
        double current = Math.min(request.currentSeconds(), duration);
        double ratio = Math.max(0, Math.min(1, current / duration));

        progress.setCurrentSeconds(current);
        progress.setDurationSeconds(duration);
        progress.setSessionId(request.sessionId());
        progress.setCompleted(ratio >= 0.9);

        if (ratio >= 0.5 && !progress.isProgressEventEmitted()) {
            progress.setProgressEventEmitted(true);
            eventPublisher.publish(accountId, movie.getSlug(), "watch_progress", ratio,
                    (int) Math.round(current), request.sessionId(), null);
        }
        if (ratio >= 0.9 && !progress.isCompleteEventEmitted()) {
            progress.setCompleteEventEmitted(true);
            eventPublisher.publish(accountId, movie.getSlug(), "watch_complete", ratio,
                    (int) Math.round(current), request.sessionId(), null);
        }

        return toResponse(watchProgressRepository.save(progress), movie);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<WatchProgressResponse> getResume(String movieSlug, String episodeSlug) {
        UUID accountId = JwtUserContext.getCurrentAccountId();
        Movie movie = findMovie(movieSlug);
        Optional<WatchProgress> progress = episodeSlug == null || episodeSlug.isBlank()
                ? watchProgressRepository.findFirstByAccountIdAndMovieIdOrderByUpdatedAtDesc(accountId, movie.getId())
                : watchProgressRepository.findByAccountIdAndMovieIdAndEpisodeSlug(accountId, movie.getId(), episodeSlug);
        return progress.map(item -> toResponse(item, movie));
    }

    @Override
    @Transactional(readOnly = true)
    public List<ContinueWatchingItemResponse> getContinueWatching(int limit) {
        UUID accountId = JwtUserContext.getCurrentAccountId();
        List<WatchProgress> recent = watchProgressRepository.findTop50ByAccountIdOrderByUpdatedAtDesc(accountId);

        Set<UUID> seenMovies = new HashSet<>();
        List<ContinueWatchingItemResponse> items = new ArrayList<>();

        for (WatchProgress progress : recent) {
            if (items.size() >= limit) {
                break;
            }
            // Keep only the most recent episode per movie and skip finished ones
            if (progress.isCompleted() || !seenMovies.add(progress.getMovieId())) {
                continue;
            }

            Optional<Movie> movieOpt = movieRepository.findById(progress.getMovieId())
                    .filter(Movie::isVisible);
            if (movieOpt.isEmpty()) {
                continue;
            }
            Movie movie = movieOpt.get();

            String episodeName = episodeRepository
                    .findFirstByMovieIdAndEpisodeSlugOrderBySortOrderAsc(movie.getId(), progress.getEpisodeSlug())
                    .map(Episode::getSourceEpisodeName)
                    .orElse(progress.getEpisodeSlug());

            double ratio = progress.getDurationSeconds() > 0
                    ? Math.min(1, progress.getCurrentSeconds() / progress.getDurationSeconds()) : 0;

            items.add(new ContinueWatchingItemResponse(
                    movie.getId(),
                    movie.getSlug(),
                    movie.getDisplayTitle(),
                    movie.getOriginName(),
                    movie.getDisplayPoster(),
                    movie.getThumbUrl(),
                    movie.getReleaseYear(),
                    movie.getEpisodeCurrent(),
                    movie.getEpisodeTotal(),
                    movie.getQuality(),
                    movie.getTime(),
                    movie.getCategories().stream().map(MovieCategory::getName).toList(),
                    progress.getEpisodeSlug(),
                    episodeName,
                    progress.getCurrentSeconds(),
                    progress.getDurationSeconds(),
                    ratio,
                    progress.getUpdatedAt()));
        }

        return items;
    }

    private Movie findMovie(String slug) {
        return movieRepository.findBySlug(slug)
                .filter(Movie::isVisible)
                .orElseThrow(() -> new AppException(ErrorCode.MOVIE_NOT_FOUND));
    }

    private WatchProgressResponse toResponse(WatchProgress item, Movie movie) {
        double ratio = item.getDurationSeconds() > 0
                ? Math.min(1, item.getCurrentSeconds() / item.getDurationSeconds()) : 0;
        return new WatchProgressResponse(item.getId(), movie.getId(), movie.getSlug(),
                item.getEpisodeSlug(), item.getCurrentSeconds(), item.getDurationSeconds(), ratio,
                item.isCompleted(), item.getUpdatedAt());
    }
}
