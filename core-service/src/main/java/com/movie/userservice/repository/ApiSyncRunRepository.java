package com.movie.userservice.repository;

import com.movie.userservice.entity.ApiSyncRun;
import com.movie.userservice.enums.SyncStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface ApiSyncRunRepository extends JpaRepository<ApiSyncRun, UUID> {
    Page<ApiSyncRun> findBySourceIdOrderByCreatedAtDesc(UUID sourceId, Pageable pageable);
    
    List<ApiSyncRun> findBySourceIdAndStatus(UUID sourceId, SyncStatus status);

    long countByCreatedAtAfter(java.time.LocalDateTime date);
    
    long countByCreatedAtAfterAndStatus(java.time.LocalDateTime date, SyncStatus status);
}
