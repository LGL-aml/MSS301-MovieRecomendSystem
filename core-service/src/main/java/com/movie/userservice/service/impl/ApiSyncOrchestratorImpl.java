package com.movie.userservice.service.impl;

import com.movie.userservice.dto.request.SyncRequestDto;
import com.movie.userservice.entity.ApiSource;
import com.movie.userservice.entity.ApiSyncRun;
import com.movie.userservice.enums.SyncMode;
import com.movie.userservice.enums.SyncStatus;
import com.movie.userservice.enums.TriggerType;
import com.movie.userservice.repository.ApiSyncRunRepository;
import com.movie.userservice.service.ApiSourceService;
import com.movie.userservice.service.ApiSyncOrchestrator;
import com.movie.userservice.service.ApiSyncService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class ApiSyncOrchestratorImpl implements ApiSyncOrchestrator {

    private final ApiSyncRunRepository apiSyncRunRepository;
    private final ApiSourceService apiSourceService;
    private final ApiSyncService apiSyncService;

    @Override
    @Transactional
    public ApiSyncRun triggerSync(UUID sourceId, SyncRequestDto request, TriggerType triggerType, String triggeredBy) {
        ApiSource source = apiSourceService.getEntityById(sourceId);

        if (!source.isEnabled()) {
            throw new RuntimeException("API Source is disabled"); // TODO: Use specific exception
        }

        // Check if there is already a running sync for this source
        List<ApiSyncRun> runningSyncs = apiSyncRunRepository.findBySourceIdAndStatus(sourceId, SyncStatus.RUNNING);
        if (!runningSyncs.isEmpty()) {
            throw new RuntimeException("A sync is already running for this source");
        }

        // Create queued run
        ApiSyncRun run = ApiSyncRun.builder()
                .sourceId(sourceId)
                .triggerType(triggerType)
                .syncMode(request.getMode() != null ? request.getMode() : SyncMode.INCREMENTAL)
                .status(SyncStatus.QUEUED)
                .pageFrom(request.getPageFrom())
                .pageTo(request.getPageTo())
                .triggeredBy(triggeredBy)
                .build();

        run = apiSyncRunRepository.save(run);

        // Default fetchDetails=true so detail+episodes are always ingested unless explicitly disabled.
        boolean fetchDetails = request.getFetchDetails() == null || Boolean.TRUE.equals(request.getFetchDetails());
        UUID runId = run.getId();

        // @Async must start after commit — otherwise the worker may not see the QUEUED row yet
        // and exits silently, leaving the run stuck forever.
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    apiSyncService.executeSyncAsync(runId, fetchDetails);
                }
            });
        } else {
            apiSyncService.executeSyncAsync(runId, fetchDetails);
        }

        return run;
    }

    @Override
    public void executeSync(UUID syncRunId) {
        // This acts as a wrapper or fallback if needed, but apiSyncService handles the actual async execution to avoid proxy issues
    }
}
