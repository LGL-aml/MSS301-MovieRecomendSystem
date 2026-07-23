package com.movie.userservice.service;

import com.movie.userservice.dto.response.SearchHistoryResponse;

import java.util.List;
import java.util.UUID;

public interface SearchHistoryService {

    void log(String query, Integer resultCount);

    List<SearchHistoryResponse> recent(int limit);

    void clear();

    void delete(UUID id);
}
