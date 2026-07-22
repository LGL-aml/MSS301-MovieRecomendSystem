package com.movie.userservice.service;

import com.movie.userservice.dto.request.WatchProgressUpdateRequest;
import com.movie.userservice.entity.Movie;
import com.movie.userservice.entity.WatchProgress;
import com.movie.userservice.repository.MovieRepository;
import com.movie.userservice.repository.WatchProgressRepository;
import com.movie.userservice.service.impl.WatchProgressServiceImpl;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import java.util.Optional;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class WatchProgressServiceTest {

    @Mock
    private WatchProgressRepository progressRepository;
    @Mock
    private MovieRepository movieRepository;
    @Mock
    private com.movie.userservice.repository.EpisodeRepository episodeRepository;
    @Mock
    private RecommendationEventPublisher eventPublisher;

    private WatchProgressService service;
    private UUID accountId;
    private Movie movie;

    @BeforeEach
    void setUp() {
        service = new WatchProgressServiceImpl(progressRepository, movieRepository, episodeRepository, eventPublisher);
        accountId = UUID.randomUUID();
        Jwt jwt = Jwt.withTokenValue("token")
                .header("alg", "none")
                .subject(accountId.toString())
                .claim("email", "user@lauphim.test")
                .build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt));

        movie = new Movie();
        movie.setId(UUID.randomUUID());
        movie.setSlug("movie-a");
        movie.setName("Movie A");
        movie.setOriginName("Movie A");
        movie.setVisible(true);
        when(movieRepository.findBySlug("movie-a")).thenReturn(Optional.of(movie));
        when(progressRepository.save(any(WatchProgress.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void emitsFiftyPercentMilestoneOnlyOnce() {
        when(progressRepository.findByAccountIdAndMovieIdAndEpisodeSlug(
                accountId, movie.getId(), "episode-1"))
                .thenReturn(Optional.empty())
                .thenAnswer(invocation -> Optional.of(WatchProgress.builder()
                        .accountId(accountId)
                        .movieId(movie.getId())
                        .episodeSlug("episode-1")
                        .currentSeconds(60)
                        .durationSeconds(100)
                        .progressEventEmitted(true)
                        .build()));

        service.save("movie-a", new WatchProgressUpdateRequest("episode-1", 60, 100, "s1"));
        service.save("movie-a", new WatchProgressUpdateRequest("episode-1", 70, 100, "s1"));

        verify(eventPublisher, times(1)).publish(
                accountId, "movie-a", "watch_progress", 0.6, 60, "s1", null);
        verify(eventPublisher, never()).publish(
                accountId, "movie-a", "watch_complete", 0.7, 70, "s1", null);
    }
}
