package com.movie.userservice.controller;

import com.movie.userservice.dto.response.ApiResponse;
import com.movie.userservice.entity.BannerAd;
import com.movie.userservice.repository.BannerAdRepository;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/banners")
@RequiredArgsConstructor
@Tag(name = "Banner Ads", description = "Public banner ads endpoints")
public class BannerAdController {

    private final BannerAdRepository bannerAdRepository;

    @GetMapping("/active")
    @Operation(summary = "Get active banner ads")
    public ResponseEntity<ApiResponse<List<BannerAd>>> getActiveBanners() {
        return ResponseEntity.ok(ApiResponse.success(bannerAdRepository.findActiveBanners(), "Success"));
    }
}
