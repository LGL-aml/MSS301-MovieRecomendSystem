package com.movie.userservice.controller;

import com.movie.userservice.dto.request.InteractionEventRequest;
import com.movie.userservice.dto.request.MovieRatingRequest;
import com.movie.userservice.dto.request.WatchProgressUpdateRequest;
import com.movie.userservice.dto.response.ApiResponse;
import com.movie.userservice.dto.response.MovieRatingSummaryResponse;
import com.movie.userservice.dto.response.MovieReactionSummaryResponse;
import com.movie.userservice.dto.response.WatchProgressResponse;
import com.movie.userservice.entity.Movie;
import com.movie.userservice.enums.ReactionType;
import com.movie.userservice.exception.AppException;
import com.movie.userservice.exception.ErrorCode;
import com.movie.userservice.repository.MovieRepository;
import com.movie.userservice.service.MovieRatingService;
import com.movie.userservice.service.MovieReactionService;
import com.movie.userservice.service.RecommendationEventPublisher;
import com.movie.userservice.search.metarank.MetarankClient;
import com.movie.userservice.service.WatchProgressService;
import com.movie.userservice.util.JwtUserContext;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/interactions/movies/{movieSlug}")
@RequiredArgsConstructor
public class InteractionController {

    private final WatchProgressService watchProgressService;
    private final MovieRatingService ratingService;
    private final MovieReactionService reactionService;
    private final RecommendationEventPublisher eventPublisher;
    private final MovieRepository movieRepository;
    private final MetarankClient metarankClient;

    @PostMapping("/events")
    public ResponseEntity<ApiResponse<Void>> event(
            @PathVariable String movieSlug,
            @Valid @RequestBody InteractionEventRequest request) {
        Movie movie = movieRepository.findBySlug(movieSlug)
                .filter(Movie::isVisible)
                .orElseThrow(() -> new AppException(ErrorCode.MOVIE_NOT_FOUND));
        eventPublisher.publish(JwtUserContext.getCurrentAccountIdOrNull(), movie.getSlug(), request.eventType(),
                null, null, request.sessionId(), null);
        if (("search_click".equals(request.eventType()) || "play".equals(request.eventType()))
                && request.searchRequestId() != null) {
            metarankClient.recordInteraction(
                    request.searchRequestId(),
                    movie.getSlug(),
                    "play".equals(request.eventType()) ? "play" : "click",
                    JwtUserContext.getCurrentAccountIdOrNull(),
                    request.searchSessionId() == null || request.searchSessionId().isBlank()
                            ? request.sessionId()
                            : request.searchSessionId(),
                    request.query(),
                    request.position());
        }
        return ResponseEntity.accepted().body(ApiResponse.success(null, "Interaction accepted"));
    }

    @PutMapping("/progress")
    public ResponseEntity<ApiResponse<WatchProgressResponse>> saveProgress(
            @PathVariable String movieSlug,
            @Valid @RequestBody WatchProgressUpdateRequest request) {
        return ResponseEntity.ok(ApiResponse.success(
                watchProgressService.save(movieSlug, request), "Progress saved"));
    }

    @GetMapping("/progress")
    public ResponseEntity<ApiResponse<WatchProgressResponse>> getProgress(
            @PathVariable String movieSlug,
            @RequestParam(required = false) String episodeSlug) {
        return watchProgressService.getResume(movieSlug, episodeSlug)
                .map(value -> ResponseEntity.ok(ApiResponse.success(value, "Success")))
                .orElseGet(() -> ResponseEntity.ok(ApiResponse.success(null, "No saved progress")));
    }

    @GetMapping("/rating")
    public ResponseEntity<ApiResponse<MovieRatingSummaryResponse>> getRating(@PathVariable String movieSlug) {
        return ResponseEntity.ok(ApiResponse.success(ratingService.get(movieSlug), "Success"));
    }

    @PutMapping("/rating")
    public ResponseEntity<ApiResponse<MovieRatingSummaryResponse>> rate(
            @PathVariable String movieSlug,
            @Valid @RequestBody MovieRatingRequest request) {
        return ResponseEntity.ok(ApiResponse.success(
                ratingService.rate(movieSlug, request.score()), "Rating saved"));
    }

    @DeleteMapping("/rating")
    public ResponseEntity<ApiResponse<MovieRatingSummaryResponse>> deleteRating(@PathVariable String movieSlug) {
        return ResponseEntity.ok(ApiResponse.success(ratingService.delete(movieSlug), "Rating removed"));
    }

    @GetMapping("/reaction")
    public ResponseEntity<ApiResponse<MovieReactionSummaryResponse>> getReaction(@PathVariable String movieSlug) {
        return ResponseEntity.ok(ApiResponse.success(reactionService.get(movieSlug), "Success"));
    }

    @PutMapping("/reaction")
    public ResponseEntity<ApiResponse<MovieReactionSummaryResponse>> react(
            @PathVariable String movieSlug,
            @RequestParam ReactionType type) {
        return ResponseEntity.ok(ApiResponse.success(reactionService.react(movieSlug, type), "Reaction saved"));
    }

    @DeleteMapping("/reaction")
    public ResponseEntity<ApiResponse<MovieReactionSummaryResponse>> deleteReaction(@PathVariable String movieSlug) {
        return ResponseEntity.ok(ApiResponse.success(reactionService.remove(movieSlug), "Reaction removed"));
    }
}
