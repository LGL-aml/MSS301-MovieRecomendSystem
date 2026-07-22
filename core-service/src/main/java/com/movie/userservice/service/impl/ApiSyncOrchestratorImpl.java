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
import java.time.LocalDateTime;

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
        // Serialize creation per source at the database row level. This prevents two app replicas
        // (or a manual request racing the scheduler) from both creating an active run.
        ApiSource source = apiSourceService.getEntityByIdForUpdate(sourceId);

        if (!source.isEnabled()) {
            throw new IllegalArgumentException("Nguồn API đang bị vô hiệu hóa");
        }

        // Check if there is already a running sync for this source
        List<ApiSyncRun> runningSyncs = new java.util.ArrayList<>(
                apiSyncRunRepository.findBySourceIdAndStatus(sourceId, SyncStatus.RUNNING));
        runningSyncs.addAll(apiSyncRunRepository.findBySourceIdAndStatus(sourceId, SyncStatus.QUEUED));
        if (!runningSyncs.isEmpty()) {
            throw new IllegalArgumentException("Nguồn đã có một lượt đồng bộ đang chờ hoặc đang chạy");
        }

        SyncMode mode = request.getMode() != null ? request.getMode() : SyncMode.INCREMENTAL;
        Integer pageFrom = request.getPageFrom();
        Integer pageTo = request.getPageTo();
        if (mode == SyncMode.INCREMENTAL) {
            pageFrom = pageFrom == null ? 1 : pageFrom;
            int pageLimit = Math.max(1, source.getIncrementalPageLimit() == null
                    ? 5 : source.getIncrementalPageLimit());
            pageTo = pageTo == null ? pageFrom + pageLimit - 1 : pageTo;
        } else if (mode == SyncMode.FULL) {
            pageFrom = 1;
            pageTo = null;
        }

        // Create queued run
        ApiSyncRun run = ApiSyncRun.builder()
                .sourceId(sourceId)
                .triggerType(triggerType)
                .syncMode(mode)
                .status(SyncStatus.QUEUED)
                .pageFrom(pageFrom)
                .pageTo(pageTo)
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
                    dispatch(runId, fetchDetails);
                }
            });
        } else {
            dispatch(runId, fetchDetails);
        }

        return run;
    }

    @Override
    public void executeSync(UUID syncRunId) {
        // This acts as a wrapper or fallback if needed, but apiSyncService handles the actual async execution to avoid proxy issues
    }

    private void dispatch(UUID runId, boolean fetchDetails) {
        try {
            apiSyncService.executeSyncAsync(runId, fetchDetails);
        } catch (RuntimeException dispatchFailure) {
            log.error("Could not dispatch API sync run {} to the bounded executor", runId, dispatchFailure);
            apiSyncRunRepository.findById(runId).ifPresent(run -> {
                run.setStatus(SyncStatus.FAILED);
                run.setFinishedAt(LocalDateTime.now());
                run.setErrorSummary("Worker queue is full or unavailable");
                apiSyncRunRepository.save(run);
            });
        }
    }
}
