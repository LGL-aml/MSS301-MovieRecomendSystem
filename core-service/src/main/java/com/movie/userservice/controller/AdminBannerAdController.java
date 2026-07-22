package com.movie.userservice.controller;

import com.movie.userservice.dto.response.ApiResponse;
import com.movie.userservice.entity.BannerAd;
import com.movie.userservice.repository.BannerAdRepository;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/admin/banners")
@RequiredArgsConstructor
@Tag(name = "Admin Banner Ads", description = "Admin endpoints for banner ads")
public class AdminBannerAdController {

    private final BannerAdRepository bannerAdRepository;

    @GetMapping
    @Operation(summary = "List all banner ads")
    public ResponseEntity<ApiResponse<List<BannerAd>>> listAll() {
        return ResponseEntity.ok(ApiResponse.success(bannerAdRepository.findAll(), "Success"));
    }

    @PostMapping
    @Operation(summary = "Create a new banner ad")
    public ResponseEntity<ApiResponse<BannerAd>> create(@RequestBody BannerAd bannerAd) {
        return ResponseEntity.ok(ApiResponse.success(bannerAdRepository.save(bannerAd), "Created"));
    }

    @PutMapping("/{id}")
    @Operation(summary = "Update an existing banner ad")
    public ResponseEntity<ApiResponse<BannerAd>> update(@PathVariable UUID id, @RequestBody BannerAd bannerDetails) {
        return bannerAdRepository.findById(id).map(existing -> {
            existing.setImageUrl(bannerDetails.getImageUrl());
            existing.setTargetUrl(bannerDetails.getTargetUrl());
            existing.setActive(bannerDetails.isActive());
            existing.setStartDate(bannerDetails.getStartDate());
            existing.setEndDate(bannerDetails.getEndDate());
            return ResponseEntity.ok(ApiResponse.success(bannerAdRepository.save(existing), "Updated"));
        }).orElseGet(() -> ResponseEntity.notFound().build());
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Delete a banner ad")
    public ResponseEntity<ApiResponse<Void>> delete(@PathVariable UUID id) {
        bannerAdRepository.deleteById(id);
        return ResponseEntity.ok(ApiResponse.success(null, "Deleted"));
    }
}
