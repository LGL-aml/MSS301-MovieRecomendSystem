package com.movie.userservice.service;

import com.movie.userservice.dto.request.SyncRequestDto;
import com.movie.userservice.entity.ApiSyncRun;
import com.movie.userservice.enums.TriggerType;

import java.util.UUID;

public interface ApiSyncOrchestrator {
    ApiSyncRun triggerSync(UUID sourceId, SyncRequestDto request, TriggerType triggerType, String triggeredBy);
    void executeSync(UUID syncRunId);
}
