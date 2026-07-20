package com.movie.userservice.controller;

import com.movie.userservice.dto.response.ApiResponse;
import com.movie.userservice.dto.response.ContinueWatchingItemResponse;
import com.movie.userservice.service.WatchProgressService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/interactions/continue-watching")
@RequiredArgsConstructor
@Tag(name = "Continue Watching", description = "Movies the current user is partway through")
public class ContinueWatchingController {

    private final WatchProgressService watchProgressService;

    @GetMapping
    @Operation(summary = "List in-progress movies for the current user, most recent first")
    public ResponseEntity<ApiResponse<List<ContinueWatchingItemResponse>>> list(
            @RequestParam(defaultValue = "10") int limit) {
        int sanitizedLimit = Math.max(1, Math.min(limit, 20));
        return ResponseEntity.ok(ApiResponse.success(
                watchProgressService.getContinueWatching(sanitizedLimit), "Success"));
    }
}
