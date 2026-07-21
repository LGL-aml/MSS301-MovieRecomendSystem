package com.movie.userservice.repository;

import com.movie.userservice.entity.WatchProgress;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface WatchProgressRepository extends JpaRepository<WatchProgress, UUID> {
    Optional<WatchProgress> findByAccountIdAndMovieIdAndEpisodeSlug(
            UUID accountId, UUID movieId, String episodeSlug);

    Optional<WatchProgress> findFirstByAccountIdAndMovieIdOrderByUpdatedAtDesc(
            UUID accountId, UUID movieId);

    List<WatchProgress> findTop50ByAccountIdOrderByUpdatedAtDesc(UUID accountId);
}
