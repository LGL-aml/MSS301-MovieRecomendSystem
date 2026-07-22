package com.movie.userservice.controller;

import com.movie.userservice.dto.request.SyncRequestDto;
import com.movie.userservice.dto.request.UpdateApiSourceRequest;
import com.movie.userservice.dto.response.ApiSourceResponse;
import com.movie.userservice.dto.response.ApiSourceOperationsResponse;
import com.movie.userservice.entity.ApiSyncError;
import com.movie.userservice.entity.ApiSyncItemResult;
import com.movie.userservice.entity.ApiSyncRun;
import com.movie.userservice.enums.TriggerType;
import com.movie.userservice.service.ApiSourceService;
import com.movie.userservice.service.ApiSyncOrchestrator;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import jakarta.validation.Valid;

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

    @GetMapping("/operations")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<List<ApiSourceOperationsResponse>> getOperations(
            @RequestParam(defaultValue = "24") int windowHours) {
        return ResponseEntity.ok(apiSourceService.getOperations(windowHours));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ApiSourceResponse> getApiSourceById(@PathVariable UUID id) {
        return ResponseEntity.ok(apiSourceService.getApiSourceById(id));
    }

    @GetMapping("/{id}/operations")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ApiSourceOperationsResponse> getSourceOperations(
            @PathVariable UUID id,
            @RequestParam(defaultValue = "24") int windowHours) {
        return ResponseEntity.ok(apiSourceService.getOperations(id, windowHours));
    }

    @PatchMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ApiSourceResponse> updateApiSource(
            @PathVariable UUID id, @Valid @RequestBody UpdateApiSourceRequest request) {
        return ResponseEntity.ok(apiSourceService.updateApiSource(id, request));
    }

    @PostMapping("/{id}/health-check")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ApiSourceResponse> healthCheck(@PathVariable UUID id) {
        return ResponseEntity.ok(apiSourceService.healthCheck(id));
    }

    @PostMapping("/{id}/sync")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ApiSyncRun> triggerSync(
            @PathVariable UUID id,
            @Valid @RequestBody SyncRequestDto request,
            @AuthenticationPrincipal Jwt jwt) {
        String actor = jwt == null ? "ADMIN" : jwt.getSubject();
        return ResponseEntity.status(HttpStatus.ACCEPTED)
                .body(apiSyncOrchestrator.triggerSync(id, request, TriggerType.MANUAL, actor));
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

    @GetMapping("/{id}/sync-runs/{runId}/errors")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Page<ApiSyncError>> getSyncRunErrors(
            @PathVariable UUID id, @PathVariable UUID runId, Pageable pageable) {
        return ResponseEntity.ok(apiSourceService.getSyncErrorsByRun(id, runId, pageable));
    }

    @GetMapping("/{id}/sync-runs/{runId}/items")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Page<ApiSyncItemResult>> getSyncRunItems(
            @PathVariable UUID id, @PathVariable UUID runId, Pageable pageable) {
        return ResponseEntity.ok(apiSourceService.getSyncItemResultsByRun(id, runId, pageable));
    }

    @GetMapping("/{id}/sync-errors")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Page<ApiSyncError>> getSyncErrors(
            @PathVariable UUID id, Pageable pageable) {
        return ResponseEntity.ok(apiSourceService.getSyncErrors(id, pageable));
    }

    @PostMapping("/{id}/sync-runs/{runId}/cancel")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ApiSyncRun> cancelSync(
            @PathVariable UUID id, @PathVariable UUID runId) {
        return ResponseEntity.ok(apiSourceService.cancelSync(id, runId));
    }
}
