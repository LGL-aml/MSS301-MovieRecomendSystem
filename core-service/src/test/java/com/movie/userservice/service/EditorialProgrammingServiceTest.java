package com.movie.userservice.service;

import com.movie.userservice.dto.request.EditorialPlacementRequest;
import com.movie.userservice.dto.response.MovieReadinessResponse;
import com.movie.userservice.entity.EditorialPlacement;
import com.movie.userservice.repository.EditorialPlacementRepository;
import com.movie.userservice.repository.MovieRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class EditorialProgrammingServiceTest {

    @Mock EditorialPlacementRepository placementRepository;
    @Mock MovieRepository movieRepository;
    @Mock MovieAdminService movieAdminService;
    @Mock AuditService auditService;

    @InjectMocks EditorialProgrammingService service;

    @Test
    void rejectsMovieThatIsNotReady() {
        UUID movieId = UUID.randomUUID();
        EditorialPlacementRequest request = request(movieId);
        when(movieRepository.existsById(movieId)).thenReturn(true);
        when(movieAdminService.getReadiness(movieId)).thenReturn(new MovieReadinessResponse(
                movieId.toString(), false, 8, 9, 1, 0, List.of("Thiếu nguồn phát"), List.of()));

        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> service.create(request));

        assertTrue(exception.getMessage().contains("ready movies"));
    }

    @Test
    void rejectsOverlappingHeroPosition() {
        UUID movieId = UUID.randomUUID();
        EditorialPlacementRequest request = request(movieId);
        EditorialPlacement existing = EditorialPlacement.builder()
                .id(UUID.randomUUID())
                .movieId(UUID.randomUUID())
                .placementType("HERO")
                .placementKey("home-hero")
                .position(1)
                .enabled(true)
                .build();
        when(movieRepository.existsById(movieId)).thenReturn(true);
        when(movieAdminService.getReadiness(movieId)).thenReturn(new MovieReadinessResponse(
                movieId.toString(), true, 9, 9, 1, 1, List.of(), List.of()));
        when(placementRepository.findByPlacementTypeAndPlacementKeyOrderByPositionAsc("HERO", "home-hero"))
                .thenReturn(List.of(existing));

        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> service.create(request));

        assertTrue(exception.getMessage().contains("occupies this position"));
    }

    @Test
    void rejectsPlacementWithoutEndTime() {
        UUID movieId = UUID.randomUUID();
        EditorialPlacementRequest request = new EditorialPlacementRequest(
                movieId, "HERO", "home-hero", 1, null, null, "Campaign");

        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> service.create(request));

        assertTrue(exception.getMessage().contains("end time"));
    }

    private EditorialPlacementRequest request(UUID movieId) {
        return new EditorialPlacementRequest(
                movieId,
                "HERO",
                "home-hero",
                1,
                null,
                LocalDateTime.now().plusDays(7),
                "Campaign");
    }
}
