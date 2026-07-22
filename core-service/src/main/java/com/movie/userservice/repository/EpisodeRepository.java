package com.movie.userservice.repository;

import com.movie.userservice.entity.Episode;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface EpisodeRepository extends JpaRepository<Episode, UUID> {
    List<Episode> findByMovieIdOrderBySortOrderAsc(UUID movieId);

    List<Episode> findByMovieIdAndIsActiveTrueOrderBySortOrderAsc(UUID movieId);

    long countByMovieIdAndIsActiveTrue(UUID movieId);

    @Query("select count(e) from Episode e where e.movieId = :movieId and e.isActive = true and e.sourceM3u8Link is not null and e.sourceM3u8Link <> ''")
    long countPlayableByMovieId(@Param("movieId") UUID movieId);
    
    Optional<Episode> findByMovieIdAndSourceServerNameAndEpisodeSlug(UUID movieId, String sourceServerName, String episodeSlug);

    Optional<Episode> findFirstByMovieIdAndEpisodeSlugOrderBySortOrderAsc(UUID movieId, String episodeSlug);
    
    void deleteByMovieId(UUID movieId);
}
