package com.movie.userservice.repository;

import com.movie.userservice.entity.Watchlist;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface WatchlistRepository extends JpaRepository<Watchlist, UUID> {

    Page<Watchlist> findByAccountIdOrderByAddedAtDesc(UUID accountId, Pageable pageable);

    Optional<Watchlist> findByAccountIdAndMovieId(UUID accountId, UUID movieId);

    boolean existsByAccountIdAndMovieId(UUID accountId, UUID movieId);

    void deleteByAccountIdAndMovieId(UUID accountId, UUID movieId);

    long countByAccountId(UUID accountId);

    @Query("SELECT w.movie.id FROM Watchlist w WHERE w.accountId = :accountId")
    List<UUID> findMovieIdsByAccountId(@Param("accountId") UUID accountId);

    @Query("SELECT w.accountId FROM Watchlist w WHERE w.movie.id = :movieId")
    List<UUID> findAccountIdsByMovieId(@Param("movieId") UUID movieId);

    @Query("SELECT w.movie.id FROM Watchlist w WHERE w.accountId = :accountId AND w.movie.id IN :movieIds")
    List<UUID> findExistingWatchlistMovieIds(
            @Param("accountId") UUID accountId,
            @Param("movieIds") List<UUID> movieIds
    );
}
