package com.movie.userservice.search.meili;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

@Component
@ConditionalOnProperty(name = "app.search.meilisearch.enabled", havingValue = "true", matchIfMissing = true)
@RequiredArgsConstructor
@Slf4j
public class MovieSearchOutboxPublisher {
    private static final String TOPIC = "movie.search.index";

    private final JdbcTemplate jdbcTemplate;
    private final KafkaTemplate<String, Object> kafkaTemplate;
    private final MeterRegistry meterRegistry;
    private final AtomicLong pendingGauge = new AtomicLong();

    @PostConstruct
    void registerMetrics() {
        Gauge.builder("lauphim_search_outbox_pending", pendingGauge, AtomicLong::doubleValue)
                .description("Movie search outbox events waiting to be published")
                .register(meterRegistry);
    }

    @Scheduled(fixedDelayString = "${app.search.meilisearch.outbox-delay-ms:1000}")
    @Transactional
    public void publishPending() {
        List<MovieSearchIndexEvent> events = jdbcTemplate.query("""
                        SELECT id, movie_id, operation, occurred_at
                        FROM movie_search_outbox
                        WHERE published_at IS NULL
                        ORDER BY occurred_at
                        FOR UPDATE SKIP LOCKED
                        LIMIT 100
                        """,
                (row, index) -> new MovieSearchIndexEvent(
                        row.getObject("id", UUID.class),
                        row.getObject("movie_id", UUID.class),
                        row.getString("operation"),
                        row.getTimestamp("occurred_at").toInstant()));

        for (MovieSearchIndexEvent event : events) {
            try {
                kafkaTemplate.send(TOPIC, event.movieId().toString(), event)
                        .get(Duration.ofSeconds(5).toMillis(), java.util.concurrent.TimeUnit.MILLISECONDS);
                jdbcTemplate.update("""
                                UPDATE movie_search_outbox
                                SET published_at = now(), attempts = attempts + 1, last_error = NULL
                                WHERE id = ?
                                """,
                        event.eventId());
            } catch (Exception exception) {
                jdbcTemplate.update("""
                                UPDATE movie_search_outbox
                                SET attempts = attempts + 1, last_error = ?
                                WHERE id = ?
                                """,
                        abbreviate(exception.getMessage()), event.eventId());
                log.warn("Could not publish movie search outbox event {}: {}",
                        event.eventId(), exception.getMessage());
            }
        }
        Long pending = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM movie_search_outbox WHERE published_at IS NULL", Long.class);
        pendingGauge.set(pending == null ? 0 : pending);
    }

    @Scheduled(cron = "0 30 3 * * *")
    public void removePublishedHistory() {
        int removed = jdbcTemplate.update(
                "DELETE FROM movie_search_outbox WHERE published_at < ?",
                Timestamp.from(Instant.now().minus(Duration.ofDays(7))));
        if (removed > 0) {
            log.info("Removed {} published movie search outbox rows", removed);
        }
    }

    private String abbreviate(String message) {
        if (message == null) {
            return "unknown";
        }
        return message.substring(0, Math.min(message.length(), 2000));
    }
}
