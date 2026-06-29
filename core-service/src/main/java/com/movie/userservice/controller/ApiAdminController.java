package com.movie.userservice.controller;

import com.movie.userservice.dto.request.SyncRequestDto;
import com.movie.userservice.dto.request.UpdateApiSourceRequest;
import com.movie.userservice.dto.response.ApiSourceResponse;
import com.movie.userservice.entity.ApiSyncRun;
import com.movie.userservice.enums.TriggerType;
import com.movie.userservice.service.ApiSourceService;
import com.movie.userservice.service.ApiSyncOrchestrator;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

@RestController
@RequestMapping("/api/admin/api-sources")
@RequiredArgsConstructor
public class ApiAdminController {

    private final ApiSourceService apiSourceService;
    private final ApiSyncOrchestrator apiSyncOrchestrator;

    @GetMapping
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<List<ApiSourceResponse>> getAllApiSources() {
        return ResponseEntity.ok(apiSourceService.getAllApiSources());
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ApiSourceResponse> getApiSourceById(@PathVariable UUID id) {
        return ResponseEntity.ok(apiSourceService.getApiSourceById(id));
    }

    @PatchMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ApiSourceResponse> updateApiSource(@PathVariable UUID id, @RequestBody UpdateApiSourceRequest request) {
        return ResponseEntity.ok(apiSourceService.updateApiSource(id, request));
    }

    @PostMapping("/{id}/health-check")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ApiSourceResponse> healthCheck(@PathVariable UUID id) {
        return ResponseEntity.ok(apiSourceService.healthCheck(id));
    }

    @PostMapping("/{id}/sync")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ApiSyncRun> triggerSync(@PathVariable UUID id, @RequestBody SyncRequestDto request) {
        // Assume context holds user, for simplicity we pass "ADMIN"
        return ResponseEntity.ok(apiSyncOrchestrator.triggerSync(id, request, TriggerType.MANUAL, "ADMIN"));
    }

    @GetMapping("/{id}/sync-runs")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Page<ApiSyncRun>> getSyncRuns(@PathVariable UUID id, Pageable pageable) {
        return ResponseEntity.ok(apiSourceService.getSyncRunsBySourceId(id, pageable));
    }

    @GetMapping("/{id}/sync-runs/{runId}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ApiSyncRun> getSyncRun(@PathVariable UUID id, @PathVariable UUID runId) {
        return ResponseEntity.ok(apiSourceService.getSyncRunById(id, runId));
    }
}
