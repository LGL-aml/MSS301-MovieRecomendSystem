package com.movie.userservice.service;

import com.movie.userservice.dto.request.EditorialPlacementRequest;
import com.movie.userservice.dto.response.EditorialPlacementResponse;
import com.movie.userservice.entity.EditorialPlacement;
import com.movie.userservice.entity.Movie;
import com.movie.userservice.exception.AppException;
import com.movie.userservice.exception.ErrorCode;
import com.movie.userservice.repository.EditorialPlacementRepository;
import com.movie.userservice.repository.MovieRepository;
import com.movie.userservice.util.JwtUserContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.beans.factory.annotation.Value;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class EditorialProgrammingService {

    private final EditorialPlacementRepository placementRepository;
    private final MovieRepository movieRepository;
    private final MovieAdminService movieAdminService;
    private final AuditService auditService;

    @Value("${app.home.hero.editorial-slots:3}")
    private int heroEditorialSlots;

    @Transactional(readOnly = true)
    public List<EditorialPlacementResponse> list(String placementType, String placementKey) {
        return placementRepository.findByPlacementTypeAndPlacementKeyOrderByPositionAsc(
                        normalizeType(placementType), normalizeKey(placementKey))
                .stream().map(this::toResponse).toList();
    }

    @Transactional
    public EditorialPlacementResponse create(EditorialPlacementRequest request) {
        validateRequest(request, null);
        UUID actor = JwtUserContext.getCurrentAccountIdOrNull();
        EditorialPlacement placement = EditorialPlacement.builder()
                .movieId(request.movieId())
                .placementType(normalizeType(request.placementType()))
                .placementKey(normalizeKey(request.placementKey()))
                .position(request.position())
                .startAt(request.startAt())
                .endAt(request.endAt())
                .enabled(true)
                .createdBy(actor)
                .updatedBy(actor)
                .build();
        EditorialPlacement saved = placementRepository.save(placement);
        auditService.log(actor, "EDITORIAL_PLACEMENT_CREATED", "MOVIE", request.movieId().toString(),
                "placement=" + saved.getId() + ", surface=" + saved.getPlacementKey() + ", position=" + saved.getPosition()
                        + reasonDetail(request.reason()));
        return toResponse(saved);
    }

    @Transactional
    public EditorialPlacementResponse update(UUID placementId, EditorialPlacementRequest request) {
        EditorialPlacement placement = placementRepository.findById(placementId)
                .orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND));
        validateRequest(request, placementId);
        placement.setMovieId(request.movieId());
        placement.setPlacementType(normalizeType(request.placementType()));
        placement.setPlacementKey(normalizeKey(request.placementKey()));
        placement.setPosition(request.position());
        placement.setStartAt(request.startAt());
        placement.setEndAt(request.endAt());
        placement.setEnabled(true);
        placement.setUpdatedBy(JwtUserContext.getCurrentAccountIdOrNull());
        EditorialPlacement saved = placementRepository.save(placement);
        auditService.log(saved.getUpdatedBy(), "EDITORIAL_PLACEMENT_UPDATED", "MOVIE", request.movieId().toString(),
                "placement=" + placementId + ", position=" + saved.getPosition() + reasonDetail(request.reason()));
        return toResponse(saved);
    }

    @Transactional
    public void disable(UUID placementId, String reason) {
        if (reason == null || reason.isBlank()) throw new IllegalArgumentException("Removing a placement requires a reason");
        EditorialPlacement placement = placementRepository.findById(placementId)
                .orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND));
        placement.setEnabled(false);
        placement.setUpdatedBy(JwtUserContext.getCurrentAccountIdOrNull());
        placementRepository.save(placement);
        auditService.log(placement.getUpdatedBy(), "EDITORIAL_PLACEMENT_DISABLED", "MOVIE",
                placement.getMovieId().toString(), "placement=" + placementId + reasonDetail(reason));
    }

    private void validateRequest(EditorialPlacementRequest request, UUID ignoredPlacementId) {
        if (!"HERO".equals(normalizeType(request.placementType()))) {
            throw new IllegalArgumentException("Only HERO placements are currently supported");
        }
        if (request.position() > Math.max(heroEditorialSlots, 1)) {
            throw new IllegalArgumentException("Hero position exceeds the configured editorial slot count");
        }
        if (request.endAt() == null) {
            throw new IllegalArgumentException("Hero placement requires an end time");
        }
        if (request.startAt() != null && request.endAt() != null && !request.endAt().isAfter(request.startAt())) {
            throw new IllegalArgumentException("Placement end must be after start");
        }
        if (!movieRepository.existsById(request.movieId())) throw new AppException(ErrorCode.CATALOG_NOT_FOUND);
        if (!movieAdminService.getReadiness(request.movieId()).ready()) {
            throw new IllegalArgumentException("Only ready movies can be placed on the home page");
        }

        List<EditorialPlacement> existing = placementRepository.findByPlacementTypeAndPlacementKeyOrderByPositionAsc(
                normalizeType(request.placementType()), normalizeKey(request.placementKey()));
        boolean conflict = existing.stream()
                .filter(EditorialPlacement::isEnabled)
                .filter(item -> ignoredPlacementId == null || !item.getId().equals(ignoredPlacementId))
                .filter(item -> item.getPosition().equals(request.position()))
                .anyMatch(item -> overlaps(item.getStartAt(), item.getEndAt(), request.startAt(), request.endAt()));
        if (conflict) throw new IllegalArgumentException("Another placement already occupies this position in the selected time window");
    }

    private boolean overlaps(LocalDateTime startA, LocalDateTime endA, LocalDateTime startB, LocalDateTime endB) {
        boolean aEndsAfterBStarts = endA == null || startB == null || endA.isAfter(startB);
        boolean bEndsAfterAStarts = endB == null || startA == null || endB.isAfter(startA);
        return aEndsAfterBStarts && bEndsAfterAStarts;
    }

    private EditorialPlacementResponse toResponse(EditorialPlacement placement) {
        Movie movie = movieRepository.findById(placement.getMovieId())
                .orElseThrow(() -> new AppException(ErrorCode.CATALOG_NOT_FOUND));
        return new EditorialPlacementResponse(
                placement.getId().toString(), movie.getId().toString(), movie.getDisplayTitle(), movie.getDisplayPoster(),
                placement.getPlacementType(), placement.getPlacementKey(), placement.getPosition(), placement.getStartAt(),
                placement.getEndAt(), placement.isEnabled(), placement.getUpdatedAt()
        );
    }

    private String normalizeType(String value) {
        return value == null ? "HERO" : value.trim().toUpperCase();
    }

    private String normalizeKey(String value) {
        return value == null || value.isBlank() ? "home-hero" : value.trim().toLowerCase();
    }

    private String reasonDetail(String reason) {
        if (reason == null || reason.isBlank()) return "";
        String normalized = reason.trim();
        return ", reason=" + (normalized.length() <= 500 ? normalized : normalized.substring(0, 500));
    }
}
