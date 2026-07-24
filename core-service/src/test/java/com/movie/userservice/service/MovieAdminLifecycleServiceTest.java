package com.movie.userservice.service;

import com.movie.userservice.dto.request.MovieLifecycleRequest;
import com.movie.userservice.dto.response.AdminMovieResponse;
import com.movie.userservice.dto.response.MovieReadinessResponse;
import com.movie.userservice.entity.Movie;
import com.movie.userservice.entity.MovieCategory;
import com.movie.userservice.enums.ContentLifecycleStatus;
import com.movie.userservice.enums.PremiumType;
import com.movie.userservice.repository.EpisodeRepository;
import com.movie.userservice.repository.MovieCategoryRepository;
import com.movie.userservice.repository.MovieCountryRepository;
import com.movie.userservice.repository.MovieRepository;
import com.movie.userservice.service.impl.MovieAdminServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.LinkedHashSet;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class MovieAdminLifecycleServiceTest {

    @Mock MovieRepository movieRepository;
    @Mock MovieCategoryRepository movieCategoryRepository;
    @Mock MovieCountryRepository movieCountryRepository;
    @Mock EpisodeRepository episodeRepository;
    @Mock ContentAccessService contentAccessService;
    @Mock MoviePlanLinkService moviePlanLinkService;
    @Mock AuditService auditService;
    @Mock CloudinaryMediaService cloudinaryMediaService;

    @InjectMocks MovieAdminServiceImpl service;

    private Movie movie;

    @BeforeEach
    void setUp() {
        MovieCategory category = new MovieCategory();
        category.setId(UUID.randomUUID());
        category.setName("Action");
        category.setSlug("action");
        LinkedHashSet<MovieCategory> categories = new LinkedHashSet<>();
        categories.add(category);

        movie = Movie.builder()
                .id(UUID.randomUUID())
                .slug("ready-movie")
                .name("Ready Movie")
                .originName("Ready Movie")
                .content("A complete description")
                .posterUrl("https://cdn.example/poster.jpg")
                .releaseYear(2026)
                .categories(categories)
                .countries(new LinkedHashSet<>())
                .popularityScore(0)
                .releaseRank(0)
                .freeEpisodeLimit(2)
                .isVisible(false)
                .lifecycleStatus(ContentLifecycleStatus.READY)
                .build();
    }

    @Test
    void readinessBlocksMovieWithoutPlayableEpisode() {
        when(movieRepository.findById(movie.getId())).thenReturn(Optional.of(movie));
        when(episodeRepository.countByMovieIdAndIsActiveTrue(movie.getId())).thenReturn(1L);
        when(episodeRepository.countPlayableByMovieId(movie.getId())).thenReturn(0L);
        when(contentAccessService.getEffectivePremiumType(movie)).thenReturn(PremiumType.FREE);

        MovieReadinessResponse response = service.getReadiness(movie.getId());

        assertFalse(response.ready());
        assertTrue(response.blockingIssues().contains("Không có nguồn phát HLS hợp lệ"));
    }

    @Test
    void publishMakesReadyMovieVisible() {
        movie.setVisible(false);
        movie.setLifecycleStatus(ContentLifecycleStatus.READY);
        when(movieRepository.findById(movie.getId())).thenReturn(Optional.of(movie));
        when(episodeRepository.countByMovieIdAndIsActiveTrue(movie.getId())).thenReturn(1L);
        when(episodeRepository.countPlayableByMovieId(movie.getId())).thenReturn(1L);
        when(contentAccessService.getEffectivePremiumType(movie)).thenReturn(PremiumType.FREE);
        when(movieRepository.save(any(Movie.class))).thenAnswer(invocation -> invocation.getArgument(0));

        AdminMovieResponse response = service.transitionLifecycle(
                movie.getId(), ContentLifecycleStatus.PUBLISHED, new MovieLifecycleRequest(null, null, null));

        assertTrue(movie.isVisible());
        assertEquals(ContentLifecycleStatus.PUBLISHED, movie.getLifecycleStatus());
        assertTrue(response.readyToPublish());
        verify(auditService).log(any(), eq("MOVIE_LIFECYCLE_CHANGED"), eq("MOVIE"), eq(movie.getId().toString()), any());
    }

    @Test
    void unpublishRequiresReason() {
        when(movieRepository.findById(movie.getId())).thenReturn(Optional.of(movie));

        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class, () ->
                service.transitionLifecycle(movie.getId(), ContentLifecycleStatus.UNPUBLISHED,
                        new MovieLifecycleRequest(" ", null, null)));

        assertEquals("Unpublish requires a reason", exception.getMessage());
        verify(movieRepository, never()).save(any(Movie.class));
    }
}
