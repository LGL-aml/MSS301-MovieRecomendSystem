package com.movie.userservice.service;

import com.movie.userservice.dto.response.MovieRatingSummaryResponse;
import com.movie.userservice.entity.Movie;
import com.movie.userservice.entity.MovieRating;
import com.movie.userservice.exception.AppException;
import com.movie.userservice.exception.ErrorCode;
import com.movie.userservice.repository.MovieRatingRepository;
import com.movie.userservice.repository.MovieRepository;
import com.movie.userservice.util.JwtUserContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
@RequiredArgsConstructor
public class MovieRatingService {

    private final MovieRatingRepository ratingRepository;
    private final MovieRepository movieRepository;
    private final RecommendationEventPublisher eventPublisher;

    @Transactional
    public MovieRatingSummaryResponse rate(String movieSlug, int score) {
        UUID accountId = JwtUserContext.getCurrentAccountId();
        Movie movie = findMovie(movieSlug);
        MovieRating rating = ratingRepository.findByAccountIdAndMovieId(accountId, movie.getId())
                .orElseGet(() -> MovieRating.builder()
                        .accountId(accountId)
                        .movieId(movie.getId())
                        .build());
        rating.setScore(score);
        ratingRepository.save(rating);
        ratingRepository.flush();
        eventPublisher.publish(accountId, movie.getSlug(), "rating", null, null, null, score);
        return summary(movie, accountId);
    }

    @Transactional
    public MovieRatingSummaryResponse delete(String movieSlug) {
        UUID accountId = JwtUserContext.getCurrentAccountId();
        Movie movie = findMovie(movieSlug);
        ratingRepository.findByAccountIdAndMovieId(accountId, movie.getId())
                .ifPresent(rating -> {
                    ratingRepository.delete(rating);
                    eventPublisher.publish(accountId, movie.getSlug(), "rating_removed");
                });
        ratingRepository.flush();
        return summary(movie, accountId);
    }

    @Transactional(readOnly = true)
    public MovieRatingSummaryResponse get(String movieSlug) {
        UUID accountId = JwtUserContext.getCurrentAccountId();
        return summary(findMovie(movieSlug), accountId);
    }

    private MovieRatingSummaryResponse summary(Movie movie, UUID accountId) {
        Double average = ratingRepository.averageScoreByMovieId(movie.getId());
        Integer userRating = ratingRepository.findByAccountIdAndMovieId(accountId, movie.getId())
                .map(MovieRating::getScore)
                .orElse(null);
        return new MovieRatingSummaryResponse(movie.getId(), movie.getSlug(),
                average == null ? 0 : Math.round(average * 100.0) / 100.0,
                ratingRepository.countByMovieId(movie.getId()), userRating);
    }

    private Movie findMovie(String slug) {
        return movieRepository.findBySlug(slug)
                .filter(Movie::isVisible)
                .orElseThrow(() -> new AppException(ErrorCode.MOVIE_NOT_FOUND));
    }
}
