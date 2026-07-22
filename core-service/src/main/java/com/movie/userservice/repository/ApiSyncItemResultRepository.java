package com.movie.userservice.repository;

import com.movie.userservice.entity.ApiSyncItemResult;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface ApiSyncItemResultRepository extends JpaRepository<ApiSyncItemResult, UUID> {
    Page<ApiSyncItemResult> findBySyncRunId(UUID syncRunId, Pageable pageable);
}
