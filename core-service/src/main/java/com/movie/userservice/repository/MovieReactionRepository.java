package com.movie.userservice.repository;

import com.movie.userservice.entity.MovieReaction;
import com.movie.userservice.enums.ReactionType;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface MovieReactionRepository extends JpaRepository<MovieReaction, UUID> {
    Optional<MovieReaction> findByAccountIdAndMovieId(UUID accountId, UUID movieId);

    long countByMovieIdAndReactionType(UUID movieId, ReactionType reactionType);
}
