package com.movie.userservice.scheduler;

import com.movie.userservice.dto.request.MovieLifecycleRequest;
import com.movie.userservice.entity.Movie;
import com.movie.userservice.enums.ContentLifecycleStatus;
import com.movie.userservice.repository.MovieRepository;
import com.movie.userservice.service.MovieAdminService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

@Component
@RequiredArgsConstructor
@Slf4j
public class MovieAvailabilityScheduler {

    private final MovieRepository movieRepository;
    private final MovieAdminService movieAdminService;

    @Scheduled(fixedDelayString = "${app.catalog.availability-check-delay-ms:30000}")
    public void applyAvailabilityWindows() {
        LocalDateTime now = LocalDateTime.now();
        for (Movie movie : movieRepository.findByLifecycleStatusAndAvailabilityStartAtLessThanEqual(
                ContentLifecycleStatus.SCHEDULED, now)) {
            try {
                movieAdminService.transitionLifecycle(movie.getId(), ContentLifecycleStatus.PUBLISHED,
                        new MovieLifecycleRequest("Scheduled publication", null, movie.getAvailabilityEndAt()));
            } catch (Exception exception) {
                log.warn("Scheduled publication blocked for movie {}: {}", movie.getId(), exception.getMessage());
            }
        }

        for (Movie movie : movieRepository.findByIsVisibleTrueAndAvailabilityEndAtLessThanEqual(now)) {
            try {
                movieAdminService.transitionLifecycle(movie.getId(), ContentLifecycleStatus.UNPUBLISHED,
                        new MovieLifecycleRequest("Availability window ended", null, null));
            } catch (Exception exception) {
                log.warn("Scheduled unpublish failed for movie {}: {}", movie.getId(), exception.getMessage());
            }
        }
    }
}
