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

    List<ApiSyncRun> findBySourceIdAndCreatedAtAfterOrderByCreatedAtDesc(
            UUID sourceId, java.time.LocalDateTime createdAt);

    java.util.Optional<ApiSyncRun> findFirstBySourceIdOrderByCreatedAtDesc(UUID sourceId);

    List<ApiSyncRun> findTop10BySourceIdOrderByCreatedAtDesc(UUID sourceId);

    boolean existsBySourceIdAndTriggerTypeAndCreatedAtAfter(
            UUID sourceId,
            com.movie.userservice.enums.TriggerType triggerType,
            java.time.LocalDateTime createdAt);

    List<ApiSyncRun> findByStatusInAndUpdatedAtBefore(
            java.util.Collection<SyncStatus> statuses, java.time.LocalDateTime updatedAt);

    long countByCreatedAtAfter(java.time.LocalDateTime date);
    
    long countByCreatedAtAfterAndStatus(java.time.LocalDateTime date, SyncStatus status);
}
