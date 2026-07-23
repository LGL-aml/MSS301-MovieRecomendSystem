package com.movie.userservice.dto.response;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class DashboardStatsResponse {
    private long total;
    private long visible;
    private long hidden;
    private long featured;
    private long hot;
    private long syncToday;
    private long syncErrors;
    private String apiHealth;
    private long totalUsers;
    private java.util.List<RecentActivityDto> recentActivities;
}
