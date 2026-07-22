package com.movie.userservice.repository;

import com.movie.userservice.entity.ApiSyncError;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface ApiSyncErrorRepository extends JpaRepository<ApiSyncError, UUID> {
    Page<ApiSyncError> findBySyncRunId(UUID syncRunId, Pageable pageable);
    
    List<ApiSyncError> findBySyncRunIdAndResolvedFalse(UUID syncRunId);

    Page<ApiSyncError> findBySourceIdOrderByCreatedAtDesc(UUID sourceId, Pageable pageable);

    long countBySourceIdAndResolvedFalse(UUID sourceId);
}
