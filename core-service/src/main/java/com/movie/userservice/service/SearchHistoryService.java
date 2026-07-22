package com.movie.userservice.service;

import com.movie.userservice.dto.response.SearchHistoryResponse;

import java.util.List;

public interface SearchHistoryService {

    void log(String query, Integer resultCount);

    List<SearchHistoryResponse> recent(int limit);

    void clear();
}
