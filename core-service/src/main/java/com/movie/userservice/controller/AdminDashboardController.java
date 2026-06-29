package com.movie.userservice.controller;

import com.movie.userservice.dto.response.ApiResponse;
import com.movie.userservice.dto.response.DashboardStatsResponse;
import com.movie.userservice.enums.SyncStatus;
import com.movie.userservice.repository.ApiSyncRunRepository;
import com.movie.userservice.repository.MovieRepository;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.time.LocalDateTime;

@RestController
@RequestMapping("/api/admin/dashboard")
@RequiredArgsConstructor
@Tag(name = "Admin Dashboard", description = "Admin dashboard statistics")
@PreAuthorize("hasRole('ADMIN')")
public class AdminDashboardController {

    private final MovieRepository movieRepository;
    private final ApiSyncRunRepository apiSyncRunRepository;

    @GetMapping("/stats")
    @Operation(summary = "Get dashboard stats")
    public ResponseEntity<ApiResponse<DashboardStatsResponse>> getStats() {
        LocalDateTime startOfDay = LocalDate.now().atStartOfDay();

        long total = movieRepository.count();
        long visible = movieRepository.countByIsVisibleTrue();
        long hidden = movieRepository.countByIsVisibleFalse();
        long featured = movieRepository.countByIsFeaturedTrue();
        long hot = movieRepository.countByIsHotTrue();
        
        long syncToday = apiSyncRunRepository.countByCreatedAtAfter(startOfDay);
        long syncErrors = apiSyncRunRepository.countByCreatedAtAfterAndStatus(startOfDay, SyncStatus.FAILED)
                + apiSyncRunRepository.countByCreatedAtAfterAndStatus(startOfDay, SyncStatus.PARTIAL_SUCCESS);

        DashboardStatsResponse stats = DashboardStatsResponse.builder()
                .total(total)
                .visible(visible)
                .hidden(hidden)
                .featured(featured)
                .hot(hot)
                .syncToday(syncToday)
                .syncErrors(syncErrors)
                .apiHealth("Healthy") // Assuming healthy for now, can be checked via HealthIndicator or KkPhimApiClient
                .build();

        return ResponseEntity.ok(ApiResponse.success(stats, "Success"));
    }
}
