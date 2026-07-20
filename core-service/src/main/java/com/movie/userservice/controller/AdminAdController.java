package com.movie.userservice.controller;

import com.movie.userservice.dto.request.AdCampaignRequest;
import com.movie.userservice.dto.response.ApiResponse;
import com.movie.userservice.entity.AdCampaign;
import com.movie.userservice.service.AdService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/admin/ads")
@RequiredArgsConstructor
@Tag(name = "Ad Management", description = "Admin ad-campaign management")
public class AdminAdController {

    private final AdService adService;

    @GetMapping
    @Operation(summary = "List all ad campaigns")
    public ResponseEntity<ApiResponse<List<AdCampaign>>> list() {
        return ResponseEntity.ok(ApiResponse.success(adService.listAll(), "Success"));
    }

    @PostMapping
    @Operation(summary = "Create an ad campaign")
    public ResponseEntity<ApiResponse<AdCampaign>> create(@Valid @RequestBody AdCampaignRequest request) {
        return ResponseEntity.ok(ApiResponse.success(adService.create(request), "Created"));
    }

    @PutMapping("/{id}/active")
    @Operation(summary = "Enable/disable an ad campaign")
    public ResponseEntity<ApiResponse<AdCampaign>> setActive(
            @PathVariable UUID id,
            @RequestParam boolean active) {
        return ResponseEntity.ok(ApiResponse.success(adService.setActive(id, active), "Updated"));
    }
}
