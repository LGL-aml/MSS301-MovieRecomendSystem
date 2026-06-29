package com.movie.userservice.service.impl;

import com.movie.userservice.client.KkPhimApiClient;
import com.movie.userservice.dto.request.UpdateApiSourceRequest;
import com.movie.userservice.dto.response.ApiSourceResponse;
import com.movie.userservice.entity.ApiSource;
import com.movie.userservice.enums.EndpointVersion;
import com.movie.userservice.enums.HealthStatus;
import com.movie.userservice.exception.AppException;
import com.movie.userservice.exception.ErrorCode;
import com.movie.userservice.repository.ApiSourceRepository;
import com.movie.userservice.service.ApiSourceService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class ApiSourceServiceImpl implements ApiSourceService {

    private final ApiSourceRepository apiSourceRepository;
    private final com.movie.userservice.repository.ApiSyncRunRepository apiSyncRunRepository;
    private final com.movie.userservice.repository.MovieRepository movieRepository;
    private final KkPhimApiClient kkPhimApiClient;

    @Override
    public List<ApiSourceResponse> getAllApiSources() {
        return apiSourceRepository.findAll().stream()
                .map(this::mapToResponse)
                .collect(Collectors.toList());
    }

    @Override
    public ApiSourceResponse getApiSourceById(UUID id) {
        return mapToResponse(getEntityById(id));
    }

    @Override
    @Transactional
    public ApiSourceResponse updateApiSource(UUID id, UpdateApiSourceRequest request) {
        ApiSource source = getEntityById(id);
        
        if (request.getName() != null) source.setName(request.getName());
        if (request.getBaseUrl() != null) source.setBaseUrl(request.getBaseUrl());
        if (request.getEnabled() != null) source.setEnabled(request.getEnabled());
        if (request.getSyncEnabled() != null) source.setSyncEnabled(request.getSyncEnabled());
        if (request.getEndpointVersion() != null) source.setEndpointVersion(request.getEndpointVersion());
        if (request.getRequestTimeoutMs() != null) source.setRequestTimeoutMs(request.getRequestTimeoutMs());
        if (request.getMaxRetries() != null) source.setMaxRetries(request.getMaxRetries());
        if (request.getRetryDelayMs() != null) source.setRetryDelayMs(request.getRetryDelayMs());
        if (request.getRateLimitPerSecond() != null) source.setRateLimitPerSecond(request.getRateLimitPerSecond());
        if (request.getCronExpression() != null) source.setCronExpression(request.getCronExpression());
        if (request.getDefaultPageSize() != null) source.setDefaultPageSize(request.getDefaultPageSize());
        if (request.getExcludedCategorySlugs() != null) source.setExcludedCategorySlugs(request.getExcludedCategorySlugs());

        return mapToResponse(apiSourceRepository.save(source));
    }

    @Override
    @Transactional
    public ApiSourceResponse healthCheck(UUID id) {
        ApiSource source = getEntityById(id);
        
        long start = System.currentTimeMillis();
        try {
            kkPhimApiClient.getLatestMovies(source, 1);
            long end = System.currentTimeMillis();
            
            source.setLastHealthStatus(HealthStatus.HEALTHY);
            source.setLastResponseTimeMs(end - start);
            source.setLastErrorMessage(null);
            
            log.info("Health check passed for source {}: {}ms", source.getCode(), (end - start));
        } catch (Exception e) {
            long end = System.currentTimeMillis();
            source.setLastHealthStatus(HealthStatus.DOWN);
            source.setLastResponseTimeMs(end - start);
            source.setLastErrorMessage(e.getMessage());
            
            log.warn("Health check failed for source {}: {}", source.getCode(), e.getMessage());
        } finally {
            source.setLastHealthCheckedAt(LocalDateTime.now());
            apiSourceRepository.save(source);
        }
        
        return mapToResponse(source);
    }

    @Override
    public ApiSource getEntityById(UUID id) {
        return apiSourceRepository.findById(id)
                .orElseThrow(() -> new AppException(ErrorCode.API_SOURCE_NOT_FOUND));
    }

    @Override
    public org.springframework.data.domain.Page<com.movie.userservice.entity.ApiSyncRun> getSyncRunsBySourceId(UUID sourceId, org.springframework.data.domain.Pageable pageable) {
        // Ensure source exists
        getEntityById(sourceId);
        return apiSyncRunRepository.findBySourceIdOrderByCreatedAtDesc(sourceId, pageable);
    }

    @Override
    public com.movie.userservice.entity.ApiSyncRun getSyncRunById(UUID sourceId, UUID runId) {
        com.movie.userservice.entity.ApiSyncRun run = apiSyncRunRepository.findById(runId)
                .orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND));
        if (!run.getSourceId().equals(sourceId)) {
            throw new AppException(ErrorCode.UNAUTHORIZED_ACCESS);
        }
        return run;
    }

    @Override
    @Transactional
    @jakarta.annotation.PostConstruct
    public void seedDefaultApiSource() {
        if (apiSourceRepository.findByCode("KKPHIM").isEmpty()) {
            ApiSource source = ApiSource.builder()
                    .code("KKPHIM")
                    .name("KKPhim")
                    .baseUrl("https://phimapi.com")
                    .enabled(true)
                    .syncEnabled(false)
                    .endpointVersion(EndpointVersion.V3)
                    .defaultPageSize(20)
                    .excludedCategorySlugs("phim-18")
                    .build();
            apiSourceRepository.save(source);
            log.info("Seeded default KKPHIM API Source");
        }

        movieRepository.findBySlug("yeu-em-bang-ca-the-gioi").ifPresent(movie -> {
            movie.setSlug("hinh-phat-vi-yeu-em");
            movieRepository.save(movie);
            log.info("Fixed bad slug for hinh-phat-vi-yeu-em");
        });
    }

    private ApiSourceResponse mapToResponse(ApiSource entity) {
        ApiSourceResponse response = new ApiSourceResponse();
        BeanUtils.copyProperties(entity, response);
        return response;
    }
}
