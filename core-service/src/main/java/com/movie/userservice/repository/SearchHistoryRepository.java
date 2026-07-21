package com.movie.userservice.repository;

import com.movie.userservice.entity.SearchHistory;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface SearchHistoryRepository extends JpaRepository<SearchHistory, UUID> {
    List<SearchHistory> findByAccountIdOrderByCreatedAtDesc(UUID accountId, Pageable pageable);

    void deleteByAccountId(UUID accountId);
}
