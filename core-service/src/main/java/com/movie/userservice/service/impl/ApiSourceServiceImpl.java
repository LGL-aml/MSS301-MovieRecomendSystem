package com.movie.userservice.service.impl;

import com.movie.userservice.client.KkPhimApiClient;
import com.movie.userservice.dto.request.UpdateApiSourceRequest;
import com.movie.userservice.dto.response.ApiSourceResponse;
import com.movie.userservice.dto.response.ApiSourceOperationsResponse;
import com.movie.userservice.entity.ApiSource;
import com.movie.userservice.entity.ApiSyncError;
import com.movie.userservice.entity.ApiSyncItemResult;
import com.movie.userservice.entity.ApiSyncRun;
import com.movie.userservice.enums.EndpointVersion;
import com.movie.userservice.enums.HealthStatus;
import com.movie.userservice.enums.SyncStatus;
import com.movie.userservice.exception.AppException;
import com.movie.userservice.exception.ErrorCode;
import com.movie.userservice.repository.ApiSourceRepository;
import com.movie.userservice.service.ApiSourceService;
import com.movie.userservice.service.ApiSyncAutoPolicy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.scheduling.support.CronExpression;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class ApiSourceServiceImpl implements ApiSourceService {

    private final ApiSourceRepository apiSourceRepository;
    private final com.movie.userservice.repository.ApiSyncRunRepository apiSyncRunRepository;
    private final com.movie.userservice.repository.ApiSyncErrorRepository apiSyncErrorRepository;
    private final com.movie.userservice.repository.ApiSyncItemResultRepository apiSyncItemResultRepository;
    private final com.movie.userservice.repository.MovieRepository movieRepository;
    private final KkPhimApiClient kkPhimApiClient;
    private final ApiSyncAutoPolicy autoPolicy;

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
        ApiSource source = getEntityByIdForUpdate(id);
        boolean enablingAutoSync = Boolean.TRUE.equals(request.getSyncEnabled()) && !source.isSyncEnabled();

        validateUpdate(request);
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
        if (request.getScheduleZoneId() != null) source.setScheduleZoneId(request.getScheduleZoneId());
        if (request.getIncrementalPageLimit() != null) source.setIncrementalPageLimit(request.getIncrementalPageLimit());
        if (request.getDefaultPageSize() != null) source.setDefaultPageSize(request.getDefaultPageSize());
        if (request.getExcludedCategorySlugs() != null) source.setExcludedCategorySlugs(request.getExcludedCategorySlugs());

        if (source.isSyncEnabled() && (source.getCronExpression() == null || source.getCronExpression().isBlank())) {
            throw new IllegalArgumentException("Phải cấu hình cron hợp lệ trước khi bật đồng bộ tự động");
        }
        if (source.isSyncEnabled() && !source.isEnabled()) {
            throw new IllegalArgumentException("Phải cho phép gọi nguồn trước khi bật đồng bộ tự động");
        }
        if (enablingAutoSync) {
            long startedAt = System.currentTimeMillis();
            try {
                kkPhimApiClient.getLatestMovies(source, 1);
                source.setLastHealthStatus(HealthStatus.HEALTHY);
                source.setLastResponseTimeMs(System.currentTimeMillis() - startedAt);
                source.setLastHealthCheckedAt(LocalDateTime.now());
                source.setLastErrorMessage(null);
            } catch (RuntimeException preflightFailure) {
                throw new IllegalArgumentException(
                        "Không thể bật auto-sync vì preflight tới provider thất bại: " + preflightFailure.getMessage());
            }
        }

        return mapToResponse(apiSourceRepository.save(source));
    }

    @Override
    @Transactional(readOnly = true)
    public List<ApiSourceOperationsResponse> getOperations(int windowHours) {
        int normalizedWindow = Math.min(Math.max(windowHours, 1), 24 * 30);
        return apiSourceRepository.findAll().stream()
                .map(source -> buildOperations(source, normalizedWindow))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public ApiSourceOperationsResponse getOperations(UUID id, int windowHours) {
        return buildOperations(getEntityById(id), Math.min(Math.max(windowHours, 1), 24 * 30));
    }

    @Override
    @Transactional(readOnly = true)
    public Page<ApiSyncError> getSyncErrors(UUID sourceId, Pageable pageable) {
        getEntityById(sourceId);
        return apiSyncErrorRepository.findBySourceIdOrderByCreatedAtDesc(sourceId, pageable);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<ApiSyncError> getSyncErrorsByRun(UUID sourceId, UUID runId, Pageable pageable) {
        getSyncRunById(sourceId, runId);
        return apiSyncErrorRepository.findBySyncRunId(runId, pageable);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<ApiSyncItemResult> getSyncItemResultsByRun(UUID sourceId, UUID runId, Pageable pageable) {
        getSyncRunById(sourceId, runId);
        return apiSyncItemResultRepository.findBySyncRunId(runId, pageable);
    }

    @Override
    @Transactional
    public ApiSyncRun cancelSync(UUID sourceId, UUID runId) {
        ApiSyncRun run = getSyncRunById(sourceId, runId);
        if (run.getStatus() != SyncStatus.QUEUED && run.getStatus() != SyncStatus.RUNNING) {
            throw new IllegalArgumentException("Chỉ có thể hủy lượt đồng bộ đang chờ hoặc đang chạy");
        }
        run.setStatus(SyncStatus.CANCELLED);
        run.setFinishedAt(LocalDateTime.now());
        run.setErrorSummary("Cancelled by administrator");
        return apiSyncRunRepository.save(run);
    }

    @Override
    @Transactional
    public ApiSourceResponse healthCheck(UUID id) {
        ApiSource source = getEntityById(id);
        
        long start = System.currentTimeMillis();
        try {
            kkPhimApiClient.getLatestMovies(source, 1);
            long end = System.currentTimeMillis();
            
            long responseTime = end - start;
            long degradedThreshold = Math.max(1_000L,
                    (source.getRequestTimeoutMs() == null ? 15_000L : source.getRequestTimeoutMs()) * 8L / 10L);
            source.setLastHealthStatus(responseTime >= degradedThreshold
                    ? HealthStatus.DEGRADED : HealthStatus.HEALTHY);
            source.setLastResponseTimeMs(responseTime);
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
    public ApiSource getEntityByIdForUpdate(UUID id) {
        return apiSourceRepository.findByIdForUpdate(id)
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
                    .cronExpression("0 0 */6 * * *")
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

    private ApiSourceOperationsResponse buildOperations(ApiSource source, int windowHours) {
        LocalDateTime now = LocalDateTime.now();
        List<ApiSyncRun> runs = apiSyncRunRepository
                .findBySourceIdAndCreatedAtAfterOrderByCreatedAtDesc(
                        source.getId(), now.minusHours(windowHours));
        ApiSyncRun activeRun = runs.stream()
                .filter(run -> run.getStatus() == SyncStatus.RUNNING || run.getStatus() == SyncStatus.QUEUED)
                .findFirst()
                .orElse(null);
        ApiSyncRun latestRun = apiSyncRunRepository.findFirstBySourceIdOrderByCreatedAtDesc(source.getId())
                .orElse(null);
        long successful = runs.stream().filter(run -> run.getStatus() == SyncStatus.SUCCESS).count();
        long partial = runs.stream().filter(run -> run.getStatus() == SyncStatus.PARTIAL_SUCCESS).count();
        long failed = runs.stream().filter(run -> run.getStatus() == SyncStatus.FAILED).count();
        long completed = successful + partial + failed;
        // Partial runs stay visible as degraded outcomes; they must not inflate the true success rate.
        double successRate = completed == 0 ? 0.0 : successful / (double) completed;
        long received = sum(runs, ApiSyncRun::getItemsReceived);
        long processed = sum(runs, ApiSyncRun::getItemsProcessed);
        long created = sum(runs, ApiSyncRun::getItemsCreated);
        long updated = sum(runs, ApiSyncRun::getItemsUpdated);
        long itemsFailed = sum(runs, ApiSyncRun::getItemsFailed);
        long runMinutes = runs.stream()
                .filter(run -> run.getStartedAt() != null)
                .mapToLong(run -> Math.max(1, Duration.between(
                        run.getStartedAt(), run.getFinishedAt() == null ? now : run.getFinishedAt()).toMinutes()))
                .sum();
        Long lagMinutes = source.getLastSuccessfulSyncAt() == null
                ? null
                : Math.max(0, Duration.between(source.getLastSuccessfulSyncAt(), now).toMinutes());
        ApiSyncAutoPolicy.Decision autoDecision = autoPolicy.evaluate(source, Instant.now());
        List<String> reasons = new java.util.ArrayList<>();
        String operationalStatus;
        if (!source.isEnabled()) {
            operationalStatus = "DISABLED";
            reasons.add("Nguồn đã bị vô hiệu hóa bởi quản trị viên");
        } else if (activeRun != null) {
            operationalStatus = "RUNNING";
            reasons.add("Đang có một lượt đồng bộ hoạt động");
        } else if (source.getLastHealthStatus() == HealthStatus.DOWN) {
            operationalStatus = "CRITICAL";
            reasons.add("Kiểm tra kết nối gần nhất thất bại");
        } else if (!source.isSyncEnabled()) {
            operationalStatus = "PAUSED";
            reasons.add("Lịch đồng bộ tự động đang tạm dừng");
        } else if (source.getLastHealthStatus() == HealthStatus.DEGRADED
                || autoDecision.backoffUntil() != null && autoDecision.backoffUntil().isAfter(Instant.now())
                || (completed > 0 && successRate < 0.9)
                || (lagMinutes != null && lagMinutes > windowHours * 60L)) {
            operationalStatus = "WARNING";
            if (source.getLastHealthStatus() == HealthStatus.DEGRADED) reasons.add("Độ trễ nhà cung cấp cao");
            if (autoDecision.backoffUntil() != null && autoDecision.backoffUntil().isAfter(Instant.now())) {
                reasons.add("Auto-sync đang cooldown sau lỗi liên tiếp");
            }
            if (completed > 0 && successRate < 0.9) reasons.add("Tỉ lệ đồng bộ thành công dưới 90%");
            if (lagMinutes != null && lagMinutes > windowHours * 60L) reasons.add("Dữ liệu đã cũ hơn cửa sổ theo dõi");
        } else if (source.getLastHealthStatus() == null || source.getLastHealthStatus() == HealthStatus.UNKNOWN) {
            operationalStatus = "UNKNOWN";
            reasons.add("Chưa có kết quả kiểm tra kết nối");
        } else {
            operationalStatus = "HEALTHY";
            reasons.add("Kết nối và lịch sử đồng bộ trong giới hạn vận hành");
        }

        return ApiSourceOperationsResponse.builder()
                .source(mapToResponse(source))
                .operationalStatus(operationalStatus)
                .statusReasons(reasons)
                .windowHours(windowHours)
                .totalRuns(runs.size())
                .successfulRuns(successful)
                .partialRuns(partial)
                .failedRuns(failed)
                .successRate(successRate)
                .itemsReceived(received)
                .itemsProcessed(processed)
                .itemsCreated(created)
                .itemsUpdated(updated)
                .itemsFailed(itemsFailed)
                .throughputPerMinute(runMinutes == 0 ? 0.0 : processed / (double) runMinutes)
                .unresolvedErrors(apiSyncErrorRepository.countBySourceIdAndResolvedFalse(source.getId()))
                .dataLagMinutes(lagMinutes)
                .nextScheduledAt(nextScheduledAt(source, now))
                .autoSyncReady(autoDecision.ready())
                .autoSyncBlockers(autoDecision.blockers())
                .consecutiveFailures(autoDecision.consecutiveFailures())
                .backoffUntil(autoDecision.backoffUntil())
                .activeRun(activeRun)
                .latestRun(latestRun)
                .build();
    }

    private long sum(List<ApiSyncRun> runs, java.util.function.Function<ApiSyncRun, Integer> getter) {
        return runs.stream().map(getter).filter(java.util.Objects::nonNull).mapToLong(Integer::longValue).sum();
    }

    private OffsetDateTime nextScheduledAt(ApiSource source, LocalDateTime ignored) {
        if (!source.isEnabled() || !source.isSyncEnabled()
                || source.getCronExpression() == null || source.getCronExpression().isBlank()) {
            return null;
        }
        try {
            ZoneId zone = ZoneId.of(autoPolicy.normalizeZone(source));
            ZonedDateTime next = CronExpression.parse(source.getCronExpression()).next(ZonedDateTime.now(zone));
            return next == null ? null : next.toOffsetDateTime();
        } catch (RuntimeException exception) {
            return null;
        }
    }

    private void validateUpdate(UpdateApiSourceRequest request) {
        if (request.getBaseUrl() != null) {
            URI uri;
            try {
                uri = URI.create(request.getBaseUrl().trim());
            } catch (IllegalArgumentException exception) {
                throw new IllegalArgumentException("URL nguồn API không hợp lệ");
            }
            if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null || uri.getUserInfo() != null) {
                throw new IllegalArgumentException("URL nguồn API phải dùng HTTPS và không chứa thông tin đăng nhập");
            }
        }
        range("Timeout", request.getRequestTimeoutMs(), 1000, 120000);
        range("Số lần retry", request.getMaxRetries(), 0, 10);
        range("Độ trễ retry", request.getRetryDelayMs(), 100, 60000);
        range("Rate limit", request.getRateLimitPerSecond(), 1, 100);
        range("Page size", request.getDefaultPageSize(), 1, 100);
        range("Số trang incremental", request.getIncrementalPageLimit(), 1, 50);
        if (request.getCronExpression() != null && !request.getCronExpression().isBlank()) {
            try {
                CronExpression.parse(request.getCronExpression());
            } catch (IllegalArgumentException exception) {
                throw new IllegalArgumentException("Cron phải có 6 trường theo định dạng Spring, ví dụ: 0 0 */6 * * *");
            }
        }
        if (request.getScheduleZoneId() != null) {
            try {
                ZoneId.of(request.getScheduleZoneId());
            } catch (RuntimeException exception) {
                throw new IllegalArgumentException("Múi giờ lịch chạy không hợp lệ, ví dụ: Asia/Ho_Chi_Minh");
            }
        }
    }

    private void range(String label, Integer value, int min, int max) {
        if (value != null && (value < min || value > max)) {
            throw new IllegalArgumentException(label + " phải nằm trong khoảng " + min + "–" + max);
        }
    }
}
