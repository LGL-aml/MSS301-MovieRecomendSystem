package com.movie.userservice.service.impl;

import com.movie.userservice.dto.response.MovieReactionSummaryResponse;
import com.movie.userservice.entity.Movie;
import com.movie.userservice.entity.MovieReaction;
import com.movie.userservice.enums.ReactionType;
import com.movie.userservice.exception.AppException;
import com.movie.userservice.exception.ErrorCode;
import com.movie.userservice.repository.MovieReactionRepository;
import com.movie.userservice.repository.MovieRepository;
import com.movie.userservice.service.MovieReactionService;
import com.movie.userservice.service.RecommendationEventPublisher;
import com.movie.userservice.util.JwtUserContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
@RequiredArgsConstructor
public class MovieReactionServiceImpl implements MovieReactionService {

    private final MovieReactionRepository reactionRepository;
    private final MovieRepository movieRepository;
    private final RecommendationEventPublisher eventPublisher;

    @Override
    @Transactional
    public MovieReactionSummaryResponse react(String movieSlug, ReactionType type) {
        UUID accountId = JwtUserContext.getCurrentAccountId();
        Movie movie = findMovie(movieSlug);
        MovieReaction reaction = reactionRepository.findByAccountIdAndMovieId(accountId, movie.getId())
                .orElseGet(() -> MovieReaction.builder()
                        .accountId(accountId)
                        .movieId(movie.getId())
                        .build());
        reaction.setReactionType(type);
        reactionRepository.save(reaction);
        reactionRepository.flush();
        eventPublisher.publish(accountId, movie.getSlug(), type == ReactionType.LIKE ? "like" : "dislike");
        return summary(movie, accountId);
    }

    @Override
    @Transactional
    public MovieReactionSummaryResponse remove(String movieSlug) {
        UUID accountId = JwtUserContext.getCurrentAccountId();
        Movie movie = findMovie(movieSlug);
        reactionRepository.findByAccountIdAndMovieId(accountId, movie.getId())
                .ifPresent(reactionRepository::delete);
        reactionRepository.flush();
        return summary(movie, accountId);
    }

    @Override
    @Transactional(readOnly = true)
    public MovieReactionSummaryResponse get(String movieSlug) {
        UUID accountId = JwtUserContext.getCurrentAccountId();
        return summary(findMovie(movieSlug), accountId);
    }

    private MovieReactionSummaryResponse summary(Movie movie, UUID accountId) {
        long likes = reactionRepository.countByMovieIdAndReactionType(movie.getId(), ReactionType.LIKE);
        long dislikes = reactionRepository.countByMovieIdAndReactionType(movie.getId(), ReactionType.DISLIKE);
        String myReaction = accountId == null ? null
                : reactionRepository.findByAccountIdAndMovieId(accountId, movie.getId())
                        .map(r -> r.getReactionType().name())
                        .orElse(null);
        return new MovieReactionSummaryResponse(movie.getId(), movie.getSlug(), likes, dislikes, myReaction);
    }

    private Movie findMovie(String slug) {
        return movieRepository.findBySlug(slug)
                .filter(Movie::isVisible)
                .orElseThrow(() -> new AppException(ErrorCode.MOVIE_NOT_FOUND));
    }
}
