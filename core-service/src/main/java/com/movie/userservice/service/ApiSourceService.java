package com.movie.userservice.service;

import com.movie.userservice.dto.request.UpdateApiSourceRequest;
import com.movie.userservice.dto.response.ApiSourceResponse;
import com.movie.userservice.dto.response.ApiSourceOperationsResponse;
import com.movie.userservice.entity.ApiSyncError;
import com.movie.userservice.entity.ApiSyncItemResult;
import com.movie.userservice.entity.ApiSource;

import java.util.List;
import java.util.UUID;

public interface ApiSourceService {
    List<ApiSourceResponse> getAllApiSources();
    ApiSourceResponse getApiSourceById(UUID id);
    ApiSourceResponse updateApiSource(UUID id, UpdateApiSourceRequest request);
    ApiSourceResponse healthCheck(UUID id);
    List<ApiSourceOperationsResponse> getOperations(int windowHours);
    ApiSourceOperationsResponse getOperations(UUID id, int windowHours);
    org.springframework.data.domain.Page<ApiSyncError> getSyncErrors(
            UUID sourceId, org.springframework.data.domain.Pageable pageable);
    org.springframework.data.domain.Page<ApiSyncError> getSyncErrorsByRun(
            UUID sourceId, UUID runId, org.springframework.data.domain.Pageable pageable);
    org.springframework.data.domain.Page<ApiSyncItemResult> getSyncItemResultsByRun(
            UUID sourceId, UUID runId, org.springframework.data.domain.Pageable pageable);
    com.movie.userservice.entity.ApiSyncRun cancelSync(UUID sourceId, UUID runId);
    
    org.springframework.data.domain.Page<com.movie.userservice.entity.ApiSyncRun> getSyncRunsBySourceId(UUID sourceId, org.springframework.data.domain.Pageable pageable);
    com.movie.userservice.entity.ApiSyncRun getSyncRunById(UUID sourceId, UUID runId);
    
    // Internal use for scheduler and orchestrator
    ApiSource getEntityById(UUID id);
    ApiSource getEntityByIdForUpdate(UUID id);
    void seedDefaultApiSource();
}
