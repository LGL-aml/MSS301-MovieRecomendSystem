package com.movie.userservice.repository;

import com.movie.userservice.entity.MovieRating;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface MovieRatingRepository extends JpaRepository<MovieRating, UUID> {
    Optional<MovieRating> findByAccountIdAndMovieId(UUID accountId, UUID movieId);

    long countByMovieId(UUID movieId);

    @Query("select avg(r.score) from MovieRating r where r.movieId = :movieId")
    Double averageScoreByMovieId(@Param("movieId") UUID movieId);
}
