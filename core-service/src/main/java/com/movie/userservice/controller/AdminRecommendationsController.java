package com.movie.userservice.controller;

import com.movie.userservice.dto.response.ApiResponse;
import com.movie.userservice.service.AdminRecommendationsService;
import com.movie.userservice.util.JwtUserContext;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;

@RestController
@RequestMapping("/api/admin/recommendations")
@RequiredArgsConstructor
@Validated
@Tag(name = "Admin Recommendations", description = "RecsysOps admin: health, KPI, path-mix, debugger")
public class AdminRecommendationsController {

    public enum SignalScope { platform, movie, user }

    public record PromoteModelRequest(
            @NotBlank @Size(max = 255) String modelVersion,
            @NotBlank @Size(min = 3, max = 1000) String reason) {}

    public record RollbackModelRequest(
            @NotBlank @Size(min = 3, max = 1000) String reason) {}

    public record TrainModelRequest(
            @NotBlank @Size(min = 3, max = 1000) String reason) {}

    private final AdminRecommendationsService adminRecommendationsService;

    @GetMapping("/overview")
    @Operation(summary = "Recsys overview: model, config, KPI, path-mix")
    public ResponseEntity<ApiResponse<Map<String, Object>>> overview(
            @RequestParam(defaultValue = "7") int windowDays) {
        return ResponseEntity.ok(ApiResponse.success(
                adminRecommendationsService.getOverview(windowDays), "Success"));
    }

    @GetMapping("/kpi")
    @Operation(summary = "Business funnel KPIs")
    public ResponseEntity<ApiResponse<Map<String, Object>>> kpi(
            @RequestParam(defaultValue = "7") int windowDays) {
        return ResponseEntity.ok(ApiResponse.success(
                adminRecommendationsService.getKpi(windowDays), "Success"));
    }

    @GetMapping("/path-mix")
    @Operation(summary = "Impression mix by reason / source / cold-start ladder")
    public ResponseEntity<ApiResponse<Map<String, Object>>> pathMix(
            @RequestParam(defaultValue = "7") int windowDays) {
        return ResponseEntity.ok(ApiResponse.success(
                adminRecommendationsService.getPathMix(windowDays), "Success"));
    }

    @GetMapping("/signals")
    @Operation(summary = "Interaction signals by platform, movie or user")
    public ResponseEntity<ApiResponse<Map<String, Object>>> signals(
            @RequestParam(defaultValue = "7") int windowDays,
            @RequestParam(defaultValue = "platform") SignalScope scope,
            @RequestParam(required = false) @Size(max = 255) String entityId) {
        if (scope != SignalScope.platform && (entityId == null || entityId.isBlank())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "entityId is required for this scope");
        }
        return ResponseEntity.ok(ApiResponse.success(
                adminRecommendationsService.getSignals(windowDays, scope.name(), entityId), "Success"));
    }

    @GetMapping("/debug/home")
    @Operation(summary = "Debug home recommendations for a user")
    public ResponseEntity<ApiResponse<Map<String, Object>>> debugHome(
            @RequestParam String userId,
            @RequestParam(defaultValue = "10") int limit) {
        return ResponseEntity.ok(ApiResponse.success(
                adminRecommendationsService.debugHome(userId, limit), "Success"));
    }

    @GetMapping("/debug/similar")
    @Operation(summary = "Debug similar recommendations for a movie")
    public ResponseEntity<ApiResponse<Map<String, Object>>> debugSimilar(
            @RequestParam String movieId,
            @RequestParam(defaultValue = "10") int limit) {
        return ResponseEntity.ok(ApiResponse.success(
                adminRecommendationsService.debugSimilar(movieId, limit), "Success"));
    }

    @GetMapping("/model")
    @Operation(summary = "Active LightGCN model status")
    public ResponseEntity<ApiResponse<Map<String, Object>>> model() {
        return ResponseEntity.ok(ApiResponse.success(
                adminRecommendationsService.getModelStatus(), "Success"));
    }

    @PostMapping("/model/reload")
    @Operation(summary = "Hot-reload active model artifact")
    public ResponseEntity<ApiResponse<Map<String, Object>>> reloadModel() {
        return ResponseEntity.ok(ApiResponse.success(
                adminRecommendationsService.reloadModel(currentActorId()), "Reloaded"));
    }

    @GetMapping("/model/versions")
    @Operation(summary = "List registered and candidate model artifacts")
    public ResponseEntity<ApiResponse<Map<String, Object>>> modelVersions() {
        return ResponseEntity.ok(ApiResponse.success(
                adminRecommendationsService.getModelVersions(), "Success"));
    }

    @GetMapping("/model/audits")
    @Operation(summary = "Model operation audit trail")
    public ResponseEntity<ApiResponse<Map<String, Object>>> modelAudits(
            @RequestParam(defaultValue = "50") int limit) {
        return ResponseEntity.ok(ApiResponse.success(
                adminRecommendationsService.getModelAudits(limit), "Success"));
    }

    @GetMapping("/model/training")
    @Operation(summary = "Get the latest model training job")
    public ResponseEntity<ApiResponse<Map<String, Object>>> modelTraining() {
        return ResponseEntity.ok(ApiResponse.success(
                adminRecommendationsService.getModelTraining(), "Success"));
    }

    @PostMapping("/model/training")
    @Operation(summary = "Build and evaluate a new candidate model")
    public ResponseEntity<ApiResponse<Map<String, Object>>> startModelTraining(
            @Valid @RequestBody TrainModelRequest request) {
        return ResponseEntity.accepted().body(ApiResponse.success(
                adminRecommendationsService.startModelTraining(request.reason(), currentActorId()),
                "Training started"));
    }

    @PostMapping("/model/promote")
    @Operation(summary = "Promote an eligible candidate model")
    public ResponseEntity<ApiResponse<Map<String, Object>>> promoteModel(
            @Valid @RequestBody PromoteModelRequest request) {
        return ResponseEntity.ok(ApiResponse.success(
                adminRecommendationsService.promoteModel(
                        request.modelVersion(), request.reason(), currentActorId()),
                "Promoted"));
    }

    @PostMapping("/model/rollback")
    @Operation(summary = "Rollback to the latest archived model")
    public ResponseEntity<ApiResponse<Map<String, Object>>> rollbackModel(
            @Valid @RequestBody RollbackModelRequest request) {
        return ResponseEntity.ok(ApiResponse.success(
                adminRecommendationsService.rollbackModel(request.reason(), currentActorId()),
                "Rolled back"));
    }

    private String currentActorId() {
        return JwtUserContext.getCurrentAccountId().toString();
    }
}
