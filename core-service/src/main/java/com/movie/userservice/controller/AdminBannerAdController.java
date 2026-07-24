package com.movie.userservice.controller;

import com.movie.userservice.dto.response.ApiResponse;
import com.movie.userservice.entity.BannerAd;
import com.movie.userservice.repository.BannerAdRepository;
import com.movie.userservice.service.FileUploadService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/admin/banners")
@RequiredArgsConstructor
@CrossOrigin(origins = "*", allowedHeaders = "*")
@Tag(name = "Admin Banner Ads", description = "Admin endpoints for banner ads")
public class AdminBannerAdController {

    private final BannerAdRepository bannerAdRepository;
    private final FileUploadService fileUploadService;

    @GetMapping
    @Operation(summary = "List all banner ads")
    public ResponseEntity<ApiResponse<List<BannerAd>>> listAll() {
        return ResponseEntity.ok(ApiResponse.success(bannerAdRepository.findAll(), "Success"));
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "Create a new banner ad with image upload or direct URL")
    public ResponseEntity<ApiResponse<BannerAd>> create(
            @RequestParam(value = "file", required = false) MultipartFile file,
            @RequestParam(value = "imageUrl", required = false) String directImageUrl,
            @RequestParam("targetUrl") String targetUrl,
            @RequestParam(value = "isActive", defaultValue = "true") boolean isActive,
            @RequestParam(value = "position", required = false, defaultValue = "HORIZONTAL") String position,
            @RequestParam(value = "startDate", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime startDate,
            @RequestParam(value = "endDate", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime endDate) {
        
        try {
            String imageUrl = (file != null && !file.isEmpty()) ? fileUploadService.uploadFile(file) : directImageUrl;
            if (imageUrl == null || imageUrl.isBlank()) {
                return ResponseEntity.badRequest().body(ApiResponse.<BannerAd>error("Must provide either a file or an imageUrl"));
            }
            BannerAd bannerAd = BannerAd.builder()
                    .imageUrl(imageUrl)
                    .targetUrl(targetUrl)
                    .isActive(isActive)
                    .position(position)
                    .startDate(startDate)
                    .endDate(endDate)
                    .build();
            return ResponseEntity.ok(ApiResponse.success(bannerAdRepository.save(bannerAd), "Created"));
        } catch (IOException e) {
            return ResponseEntity.internalServerError().body(ApiResponse.<BannerAd>error("Failed to upload image: " + e.getMessage()));
        }
    }

    @PutMapping(value = "/{id}", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "Update an existing banner ad")
    public ResponseEntity<ApiResponse<BannerAd>> update(
            @PathVariable UUID id,
            @RequestParam(value = "file", required = false) MultipartFile file,
            @RequestParam(value = "imageUrl", required = false) String directImageUrl,
            @RequestParam(value = "targetUrl", required = false) String targetUrl,
            @RequestParam(value = "isActive", required = false) Boolean isActive,
            @RequestParam(value = "position", required = false) String position,
            @RequestParam(value = "startDate", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime startDate,
            @RequestParam(value = "endDate", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime endDate) {
        
        return bannerAdRepository.findById(id).map(existing -> {
            try {
                if (file != null && !file.isEmpty()) {
                    String imageUrl = fileUploadService.uploadFile(file);
                    existing.setImageUrl(imageUrl);
                } else if (directImageUrl != null && !directImageUrl.isBlank()) {
                    existing.setImageUrl(directImageUrl);
                }
                if (targetUrl != null) {
                    existing.setTargetUrl(targetUrl);
                }
                if (isActive != null) {
                    existing.setActive(isActive);
                }
                if (position != null) {
                    existing.setPosition(position);
                }
                if (startDate != null) {
                    existing.setStartDate(startDate);
                }
                if (endDate != null) {
                    existing.setEndDate(endDate);
                }
                return ResponseEntity.ok(ApiResponse.success(bannerAdRepository.save(existing), "Updated"));
            } catch (IOException e) {
                return ResponseEntity.internalServerError().body(ApiResponse.<BannerAd>error("Failed to upload image: " + e.getMessage()));
            }
        }).orElseGet(() -> ResponseEntity.notFound().build());
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Delete a banner ad")
    public ResponseEntity<ApiResponse<Void>> delete(@PathVariable UUID id) {
        bannerAdRepository.deleteById(id);
        return ResponseEntity.ok(ApiResponse.success(null, "Deleted"));
    }
}
