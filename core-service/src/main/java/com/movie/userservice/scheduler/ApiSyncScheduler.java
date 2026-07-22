package com.movie.userservice.scheduler;

import com.movie.userservice.dto.request.SyncRequestDto;
import com.movie.userservice.entity.ApiSource;
import com.movie.userservice.enums.SyncMode;
import com.movie.userservice.enums.TriggerType;
import com.movie.userservice.repository.ApiSourceRepository;
import com.movie.userservice.service.ApiSyncOrchestrator;
import com.movie.userservice.service.ApiSourceService;
import com.movie.userservice.service.ApiSyncAutoPolicy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.support.CronExpression;
import org.springframework.stereotype.Component;
import org.springframework.beans.factory.annotation.Value;

import java.util.List;
import java.time.LocalDateTime;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import com.movie.userservice.enums.SyncStatus;
import com.movie.userservice.repository.ApiSyncRunRepository;

@Component
@RequiredArgsConstructor
@Slf4j
public class ApiSyncScheduler {

    private final ApiSourceRepository apiSourceRepository;
    private final ApiSyncOrchestrator apiSyncOrchestrator;
    private final ApiSyncRunRepository apiSyncRunRepository;
    private final ApiSourceService apiSourceService;
    private final ApiSyncAutoPolicy autoPolicy;

    @Value("${app.sync.stuck-timeout-minutes:120}")
    private int stuckTimeoutMinutes;

    // Control-plane tick. Each source keeps its own validated Spring cron expression.
    @Scheduled(fixedDelayString = "${app.sync.fixed-delay:60000}")
    public void scheduleApiSync() {
        recoverStuckRuns();
        List<ApiSource> sources = apiSourceRepository.findAll();
        LocalDateTime now = LocalDateTime.now();

        for (ApiSource source : sources) {
            if (source.isEnabled() && source.isSyncEnabled() && isDue(source, now)) {
                log.info("Triggering scheduled sync for source: {}", source.getCode());
                try {
                    // A due job first probes the provider from the worker network. DOWN sources do
                    // not consume a full ingest run and will be retried at the next cron occurrence.
                    apiSourceService.healthCheck(source.getId());
                    source = apiSourceService.getEntityById(source.getId());
                    ApiSyncAutoPolicy.Decision decision = autoPolicy.evaluate(source, Instant.now());
                    if (!decision.ready()) {
                        log.warn("Skipping scheduled sync for {}: {}", source.getCode(), decision.blockers());
                        continue;
                    }

                    SyncRequestDto request = new SyncRequestDto();
                    request.setMode(SyncMode.INCREMENTAL);
                    request.setFetchDetails(true);

                    apiSyncOrchestrator.triggerSync(source.getId(), request, TriggerType.SCHEDULED, "SYSTEM_SCHEDULER");
                } catch (Exception e) {
                    log.error("Failed to trigger scheduled sync for source: {}", source.getCode(), e);
                }
            }
        }
    }

    private boolean isDue(ApiSource source, LocalDateTime systemNow) {
        if (source.getCronExpression() == null || source.getCronExpression().isBlank()) {
            log.warn("Automatic sync is enabled for {} but cron expression is empty", source.getCode());
            return false;
        }
        try {
            ZoneId zone = ZoneId.of(autoPolicy.normalizeZone(source));
            ZonedDateTime now = ZonedDateTime.now(zone);
            ZonedDateTime scheduledAt = CronExpression.parse(source.getCronExpression())
                    .next(now.minusSeconds(75));
            LocalDateTime deduplicationStart = systemNow.minusSeconds(90);
            return scheduledAt != null
                    && !scheduledAt.isAfter(now)
                    && scheduledAt.isAfter(now.minusSeconds(75))
                    && !apiSyncRunRepository.existsBySourceIdAndTriggerTypeAndCreatedAtAfter(
                            source.getId(), TriggerType.SCHEDULED, deduplicationStart);
        } catch (RuntimeException exception) {
            log.error("Invalid cron expression for source {}: {}", source.getCode(), source.getCronExpression());
            return false;
        }
    }

    private void recoverStuckRuns() {
        LocalDateTime staleBefore = LocalDateTime.now().minusMinutes(Math.max(5, stuckTimeoutMinutes));
        List<com.movie.userservice.entity.ApiSyncRun> stuck = apiSyncRunRepository
                .findByStatusInAndUpdatedAtBefore(List.of(SyncStatus.QUEUED, SyncStatus.RUNNING), staleBefore);
        for (com.movie.userservice.entity.ApiSyncRun run : stuck) {
            run.setStatus(SyncStatus.FAILED);
            run.setFinishedAt(LocalDateTime.now());
            run.setErrorSummary("Worker heartbeat timed out; marked failed by scheduler");
            apiSyncRunRepository.save(run);
            log.error("Marked stuck API sync run {} as failed", run.getId());
        }
    }
}
