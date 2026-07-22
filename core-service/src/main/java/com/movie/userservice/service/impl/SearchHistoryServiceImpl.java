package com.movie.userservice.service.impl;

import com.movie.userservice.dto.response.SearchHistoryResponse;
import com.movie.userservice.entity.SearchHistory;
import com.movie.userservice.repository.SearchHistoryRepository;
import com.movie.userservice.service.SearchHistoryService;
import com.movie.userservice.util.JwtUserContext;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class SearchHistoryServiceImpl implements SearchHistoryService {

    private static final int MAX_LIMIT = 50;

    private final SearchHistoryRepository searchHistoryRepository;

    @Override
    @Transactional
    public void log(String query, Integer resultCount) {
        String normalized = query == null ? "" : query.trim();
        if (normalized.isEmpty()) {
            return;
        }
        UUID accountId = JwtUserContext.getCurrentAccountId();
        SearchHistory entry = SearchHistory.builder()
                .accountId(accountId)
                .query(normalized.length() > 255 ? normalized.substring(0, 255) : normalized)
                .resultCount(resultCount)
                .build();
        searchHistoryRepository.save(entry);
    }

    @Override
    @Transactional(readOnly = true)
    public List<SearchHistoryResponse> recent(int limit) {
        UUID accountId = JwtUserContext.getCurrentAccountId();
        int capped = Math.min(Math.max(limit, 1), MAX_LIMIT);
        return searchHistoryRepository
                .findByAccountIdOrderByCreatedAtDesc(accountId, PageRequest.of(0, capped)).stream()
                .map(entry -> new SearchHistoryResponse(entry.getId(), entry.getQuery(),
                        entry.getResultCount(), entry.getCreatedAt()))
                .toList();
    }

    @Override
    @Transactional
    public void clear() {
        searchHistoryRepository.deleteByAccountId(JwtUserContext.getCurrentAccountId());
    }
}
