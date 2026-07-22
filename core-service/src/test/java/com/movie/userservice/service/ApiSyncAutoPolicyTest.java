package com.movie.userservice.service;

import com.movie.userservice.entity.ApiSource;
import com.movie.userservice.entity.ApiSyncRun;
import com.movie.userservice.enums.HealthStatus;
import com.movie.userservice.enums.SyncStatus;
import com.movie.userservice.repository.ApiSyncRunRepository;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ApiSyncAutoPolicyTest {

    private final ApiSyncRunRepository repository = mock(ApiSyncRunRepository.class);
    private final ApiSyncAutoPolicy policy = new ApiSyncAutoPolicy(repository);

    @Test
    void sourceIsReadyWhenConfigurationAndHealthAreValid() {
        ApiSource source = readySource();
        when(repository.findTop10BySourceIdOrderByCreatedAtDesc(source.getId())).thenReturn(List.of());

        ApiSyncAutoPolicy.Decision decision = policy.evaluate(source, Instant.now());

        assertThat(decision.ready()).isTrue();
        assertThat(decision.blockers()).isEmpty();
        assertThat(decision.consecutiveFailures()).isZero();
    }

    @Test
    void consecutiveFailuresOpenAOneHourCooldownAfterThirdFailure() {
        ApiSource source = readySource();
        LocalDateTime oneMinuteAgo = LocalDateTime.now().minusMinutes(1);
        when(repository.findTop10BySourceIdOrderByCreatedAtDesc(source.getId())).thenReturn(List.of(
                failed(oneMinuteAgo), failed(oneMinuteAgo.minusMinutes(1)), failed(oneMinuteAgo.minusMinutes(2))));

        Instant now = Instant.now();
        ApiSyncAutoPolicy.Decision decision = policy.evaluate(source, now);

        assertThat(decision.ready()).isFalse();
        assertThat(decision.consecutiveFailures()).isEqualTo(3);
        assertThat(decision.backoffUntil()).isAfter(now.plusSeconds(50 * 60));
        assertThat(decision.blockers()).anyMatch(value -> value.contains("cooldown"));
    }

    @Test
    void aSuccessfulRunClosesTheFailureSequence() {
        ApiSource source = readySource();
        ApiSyncRun success = ApiSyncRun.builder().status(SyncStatus.SUCCESS).build();
        when(repository.findTop10BySourceIdOrderByCreatedAtDesc(source.getId())).thenReturn(List.of(
                success, failed(LocalDateTime.now().minusMinutes(1))));

        ApiSyncAutoPolicy.Decision decision = policy.evaluate(source, Instant.now());

        assertThat(decision.ready()).isTrue();
        assertThat(decision.consecutiveFailures()).isZero();
    }

    private ApiSource readySource() {
        return ApiSource.builder()
                .id(UUID.randomUUID())
                .enabled(true)
                .syncEnabled(true)
                .cronExpression("0 0 */6 * * *")
                .scheduleZoneId("Asia/Ho_Chi_Minh")
                .lastHealthStatus(HealthStatus.HEALTHY)
                .build();
    }

    private ApiSyncRun failed(LocalDateTime finishedAt) {
        return ApiSyncRun.builder().status(SyncStatus.FAILED).finishedAt(finishedAt).build();
    }
}
