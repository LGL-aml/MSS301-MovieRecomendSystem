package com.movie.userservice.repository;

import com.movie.userservice.entity.SourceMovieMapping;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface SourceMovieMappingRepository extends JpaRepository<SourceMovieMapping, UUID> {
    Optional<SourceMovieMapping> findBySourceIdAndExternalId(UUID sourceId, String externalId);
    
    Optional<SourceMovieMapping> findBySourceIdAndSourceSlug(UUID sourceId, String sourceSlug);
}
