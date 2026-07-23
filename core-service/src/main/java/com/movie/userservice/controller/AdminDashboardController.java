package com.movie.userservice.controller;

import com.movie.userservice.dto.response.ApiResponse;
import com.movie.userservice.dto.response.DashboardStatsResponse;
import com.movie.userservice.dto.response.RecentActivityDto;
import com.movie.userservice.enums.SyncStatus;
import com.movie.userservice.repository.ApiSyncRunRepository;
import com.movie.userservice.repository.MovieRepository;
import com.movie.userservice.repository.UserProfileRepository;
import com.movie.userservice.repository.AuditLogRepository;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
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
    private final UserProfileRepository userProfileRepository;
    private final AuditLogRepository auditLogRepository;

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

        long totalUsers = userProfileRepository.count();
        
        java.util.List<RecentActivityDto> recentActivities = auditLogRepository.findAllByOrderByCreatedAtDesc(PageRequest.of(0, 5))
                .stream()
                .map(log -> RecentActivityDto.builder()
                        .action(log.getAction())
                        .detail(log.getDetail() != null ? log.getDetail() : "Thay đổi " + log.getEntityType() + " " + log.getEntityId())
                        .time(log.getCreatedAt())
                        .build())
                .toList();

        DashboardStatsResponse stats = DashboardStatsResponse.builder()
                .total(total)
                .visible(visible)
                .hidden(hidden)
                .featured(featured)
                .hot(hot)
                .syncToday(syncToday)
                .syncErrors(syncErrors)
                .apiHealth("Healthy") // Assuming healthy for now, can be checked via HealthIndicator or KkPhimApiClient
                .totalUsers(totalUsers)
                .recentActivities(recentActivities)
                .build();

        return ResponseEntity.ok(ApiResponse.success(stats, "Success"));
    }
}
