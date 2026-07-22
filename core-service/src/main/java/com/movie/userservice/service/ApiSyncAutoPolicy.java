package com.movie.userservice.service;

import com.movie.userservice.entity.ApiSource;
import com.movie.userservice.entity.ApiSyncRun;
import com.movie.userservice.enums.HealthStatus;
import com.movie.userservice.enums.SyncStatus;
import com.movie.userservice.repository.ApiSyncRunRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.support.CronExpression;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

@Component
@RequiredArgsConstructor
public class ApiSyncAutoPolicy {

    private static final Duration BASE_FAILURE_BACKOFF = Duration.ofMinutes(15);
    private static final Duration MAX_FAILURE_BACKOFF = Duration.ofHours(6);

    private final ApiSyncRunRepository runRepository;

    public Decision evaluate(ApiSource source, Instant now) {
        List<String> blockers = new ArrayList<>();
        if (!source.isEnabled()) blockers.add("Nguồn API đang bị vô hiệu hóa");
        if (!source.isSyncEnabled()) blockers.add("Lịch đồng bộ tự động đang tạm dừng");
        if (source.getCronExpression() == null || source.getCronExpression().isBlank()) {
            blockers.add("Chưa cấu hình cron");
        } else if (!CronExpression.isValidExpression(source.getCronExpression())) {
            blockers.add("Cron không hợp lệ");
        }
        try {
            ZoneId.of(normalizeZone(source));
        } catch (RuntimeException invalidZone) {
            blockers.add("Múi giờ lịch chạy không hợp lệ");
        }
        if (source.getLastHealthStatus() == HealthStatus.DOWN) {
            blockers.add("Provider đang DOWN theo lần kiểm tra gần nhất");
        }

        List<ApiSyncRun> recentRuns = runRepository.findTop10BySourceIdOrderByCreatedAtDesc(source.getId());
        boolean active = recentRuns.stream().anyMatch(run ->
                run.getStatus() == SyncStatus.QUEUED || run.getStatus() == SyncStatus.RUNNING);
        if (active) blockers.add("Đã có một lượt đồng bộ đang hoạt động");

        int consecutiveFailures = 0;
        ApiSyncRun latestFailure = null;
        for (ApiSyncRun run : recentRuns) {
            if (run.getStatus() == SyncStatus.QUEUED || run.getStatus() == SyncStatus.RUNNING
                    || run.getStatus() == SyncStatus.CANCELLED) continue;
            if (run.getStatus() != SyncStatus.FAILED) break;
            if (latestFailure == null) latestFailure = run;
            consecutiveFailures++;
        }

        Instant backoffUntil = null;
        if (consecutiveFailures > 0 && latestFailure != null) {
            long multiplier = 1L << Math.min(consecutiveFailures - 1, 5);
            Duration delay = BASE_FAILURE_BACKOFF.multipliedBy(multiplier);
            if (delay.compareTo(MAX_FAILURE_BACKOFF) > 0) delay = MAX_FAILURE_BACKOFF;
            LocalDateTime failureTime = latestFailure.getFinishedAt() != null
                    ? latestFailure.getFinishedAt() : latestFailure.getUpdatedAt();
            if (failureTime != null) {
                backoffUntil = failureTime.atZone(ZoneId.systemDefault()).toInstant().plus(delay);
                if (backoffUntil.isAfter(now)) {
                    blockers.add("Đang cooldown sau " + consecutiveFailures + " lần lỗi liên tiếp");
                }
            }
        }
        return new Decision(blockers.isEmpty(), List.copyOf(blockers), consecutiveFailures, backoffUntil);
    }

    public String normalizeZone(ApiSource source) {
        return source.getScheduleZoneId() == null || source.getScheduleZoneId().isBlank()
                ? "Asia/Ho_Chi_Minh" : source.getScheduleZoneId();
    }

    public record Decision(boolean ready, List<String> blockers, int consecutiveFailures, Instant backoffUntil) {}
}
