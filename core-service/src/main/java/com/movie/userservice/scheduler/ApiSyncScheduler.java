package com.movie.userservice.scheduler;

import com.movie.userservice.dto.request.SyncRequestDto;
import com.movie.userservice.entity.ApiSource;
import com.movie.userservice.enums.SyncMode;
import com.movie.userservice.enums.TriggerType;
import com.movie.userservice.repository.ApiSourceRepository;
import com.movie.userservice.service.ApiSyncOrchestrator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
@RequiredArgsConstructor
@Slf4j
public class ApiSyncScheduler {

    private final ApiSourceRepository apiSourceRepository;
    private final ApiSyncOrchestrator apiSyncOrchestrator;

    // Run every hour to check which source needs syncing
    // Note: A more advanced approach would use Quartz for dynamic cron parsing per source.
    // Here we use a fixed interval scheduler that triggers if sync is enabled.
    @Scheduled(fixedDelayString = "${app.sync.fixed-delay:3600000}") 
    public void scheduleApiSync() {
        log.info("Running scheduled API sync check...");
        List<ApiSource> sources = apiSourceRepository.findAll();
        
        for (ApiSource source : sources) {
            if (source.isEnabled() && source.isSyncEnabled()) {
                log.info("Triggering scheduled sync for source: {}", source.getCode());
                try {
                    SyncRequestDto request = new SyncRequestDto();
                    request.setMode(SyncMode.INCREMENTAL);
                    request.setFetchDetails(true);
                    // Bound scheduled ingest so a stuck/unconfigured pageTo cannot crawl the entire catalog.
                    request.setPageFrom(1);
                    request.setPageTo(5);

                    apiSyncOrchestrator.triggerSync(source.getId(), request, TriggerType.SCHEDULED, "SYSTEM_SCHEDULER");
                } catch (Exception e) {
                    log.error("Failed to trigger scheduled sync for source: {}", source.getCode(), e);
                }
            }
        }
    }
}
