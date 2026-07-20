package com.movie.userservice.controller;

import com.movie.userservice.dto.response.AdResponse;
import com.movie.userservice.dto.response.ApiResponse;
import com.movie.userservice.enums.AdEventType;
import com.movie.userservice.enums.AdType;
import com.movie.userservice.service.AdService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/ads")
@RequiredArgsConstructor
@Tag(name = "Ads", description = "Ad serving and tracking (ad-free for subscribers)")
public class AdController {

    private final AdService adService;

    @GetMapping("/serve")
    @Operation(summary = "Serve an ad for the given slot (null if ad-free or none)")
    public ResponseEntity<ApiResponse<AdResponse>> serve(
            @RequestParam(defaultValue = "PRE_ROLL") AdType type) {
        return ResponseEntity.ok(ApiResponse.success(adService.serve(type), "Success"));
    }

    @PostMapping("/{campaignId}/impression")
    @Operation(summary = "Record an ad impression")
    public ResponseEntity<ApiResponse<Void>> impression(@PathVariable UUID campaignId) {
        adService.recordEvent(campaignId, AdEventType.IMPRESSION);
        return ResponseEntity.accepted().body(ApiResponse.success(null, "Recorded"));
    }

    @PostMapping("/{campaignId}/click")
    @Operation(summary = "Record an ad click")
    public ResponseEntity<ApiResponse<Void>> click(@PathVariable UUID campaignId) {
        adService.recordEvent(campaignId, AdEventType.CLICK);
        return ResponseEntity.accepted().body(ApiResponse.success(null, "Recorded"));
    }
}
