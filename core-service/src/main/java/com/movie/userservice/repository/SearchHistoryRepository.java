package com.movie.userservice.repository;

import com.movie.userservice.entity.SearchHistory;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;

import java.util.List;
import java.util.UUID;

public interface SearchHistoryRepository extends JpaRepository<SearchHistory, UUID> {
    List<SearchHistory> findByAccountIdOrderByCreatedAtDesc(UUID accountId, Pageable pageable);

    void deleteByAccountId(UUID accountId);

    long deleteByIdAndAccountId(UUID id, UUID accountId);

    void deleteByAccountIdAndCreatedAtBefore(UUID accountId, LocalDateTime cutoff);

    @Modifying
    @Query("delete from SearchHistory history where history.accountId = :accountId and lower(history.query) = lower(:query)")
    void deleteDuplicate(@Param("accountId") UUID accountId, @Param("query") String query);
}
