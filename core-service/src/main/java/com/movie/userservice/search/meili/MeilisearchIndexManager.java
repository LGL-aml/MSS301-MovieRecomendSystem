package com.movie.userservice.search.meili;

import com.movie.userservice.repository.MovieRepository;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.concurrent.atomic.AtomicBoolean;

@Component
@RequiredArgsConstructor
@Slf4j
public class MeilisearchIndexManager implements ApplicationRunner {
    private final MeilisearchClient client;
    private final MovieRepository movieRepository;
    private final JdbcTemplate jdbcTemplate;
    private final MeterRegistry meterRegistry;
    private final AtomicBoolean ready = new AtomicBoolean(false);
    private final AtomicBoolean rebuilding = new AtomicBoolean(false);

    @Value("${app.search.meilisearch.enabled:true}")
    private boolean enabled;

    @Override
    public void run(ApplicationArguments args) {
        Gauge.builder("lauphim_search_meilisearch_ready", ready, state -> state.get() ? 1.0 : 0.0)
                .description("Whether Meilisearch is ready to serve movie queries")
                .register(meterRegistry);
        if (!enabled) {
            log.warn("Meilisearch is disabled; PostgreSQL search is primary");
            return;
        }
        try {
            installTransactionalOutbox();
            long expectedDocuments = movieRepository.count();
            if (client.isIndexReady(expectedDocuments)) {
                client.ensureIndexAndSettings();
                ready.set(true);
                log.info("Reusing ready Meilisearch movie index with {} documents", expectedDocuments);
            } else {
                // Rebuild when the document schema, count, or semantic coverage changed.
                rebuildFromPostgres();
            }
        } catch (RuntimeException exception) {
            markUnavailable(exception);
        }
    }

    @Scheduled(
            fixedDelayString = "${app.search.meilisearch.reconcile-delay-ms:900000}",
            initialDelayString = "${app.search.meilisearch.reconcile-delay-ms:900000}")
    @Transactional(readOnly = true)
    public void reconcile() {
        if (!enabled || !rebuilding.compareAndSet(false, true)) {
            return;
        }
        try {
            client.ensureIndexAndSettings();
            client.upsert(movieRepository.findAllSearchDocuments().stream()
                    .map(MovieSearchDocument::from)
                    .toList());
            ready.set(true);
            log.info("Reconciled {} movie documents into Meilisearch", movieRepository.count());
        } catch (RuntimeException exception) {
            markUnavailable(exception);
        } finally {
            rebuilding.set(false);
        }
    }

    @Scheduled(
            fixedDelayString = "${app.search.meilisearch.recovery-delay-ms:10000}",
            initialDelayString = "${app.search.meilisearch.recovery-delay-ms:10000}")
    public void recoverWhenAvailable() {
        if (!enabled || ready.get() || rebuilding.get() || !client.isHealthy()) {
            return;
        }
        log.info("Meilisearch is reachable again; rebuilding the movie index");
        reconcile();
    }

    @Transactional(readOnly = true)
    public void rebuildFromPostgres() {
        if (!rebuilding.compareAndSet(false, true)) {
            log.info("Meilisearch rebuild is already in progress; skipping duplicate request");
            return;
        }
        try {
            var documents = movieRepository.findAllSearchDocuments().stream()
                    .map(MovieSearchDocument::from)
                    .toList();
            client.rebuild(documents);
            ready.set(true);
            log.info("Meilisearch movie index is ready with {} documents", documents.size());
        } finally {
            rebuilding.set(false);
        }
    }

    public boolean isReady() {
        return enabled && ready.get();
    }

    public void markUnavailable(Throwable exception) {
        ready.set(false);
        meterRegistry.counter("lauphim_search_meilisearch_failures_total").increment();
        log.error("Meilisearch unavailable; PostgreSQL fallback remains active: {}", exception.getMessage());
    }

    private void installTransactionalOutbox() {
        jdbcTemplate.execute("""
                CREATE TABLE IF NOT EXISTS movie_search_outbox (
                    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
                    movie_id uuid NOT NULL,
                    operation varchar(16) NOT NULL,
                    occurred_at timestamptz NOT NULL DEFAULT now(),
                    published_at timestamptz,
                    attempts integer NOT NULL DEFAULT 0,
                    last_error text
                )
                """);
        jdbcTemplate.execute("""
                CREATE INDEX IF NOT EXISTS idx_movie_search_outbox_pending
                ON movie_search_outbox (occurred_at) WHERE published_at IS NULL
                """);
        jdbcTemplate.execute("""
                CREATE OR REPLACE FUNCTION public.enqueue_movie_search_change()
                RETURNS trigger
                LANGUAGE plpgsql
                AS $$
                DECLARE affected_movie_id uuid;
                DECLARE event_operation varchar(16);
                BEGIN
                    IF TG_TABLE_NAME = 'movies' THEN
                        affected_movie_id := CASE WHEN TG_OP = 'DELETE' THEN OLD.id ELSE NEW.id END;
                        event_operation := CASE WHEN TG_OP = 'DELETE' THEN 'DELETE' ELSE 'UPSERT' END;
                    ELSE
                        affected_movie_id := CASE WHEN TG_OP = 'DELETE' THEN OLD.movie_id ELSE NEW.movie_id END;
                        event_operation := 'UPSERT';
                    END IF;
                    INSERT INTO movie_search_outbox(movie_id, operation)
                    VALUES (affected_movie_id, event_operation);
                    RETURN CASE WHEN TG_OP = 'DELETE' THEN OLD ELSE NEW END;
                END;
                $$
                """);
        installTrigger("movies", "trg_movies_search_outbox");
        installTrigger("movie_category_map", "trg_movie_category_search_outbox");
        installTrigger("movie_country_map", "trg_movie_country_search_outbox");
        log.info("Transactional movie search outbox is installed");
    }

    private void installTrigger(String table, String trigger) {
        jdbcTemplate.execute("DROP TRIGGER IF EXISTS " + trigger + " ON " + table);
        jdbcTemplate.execute("CREATE TRIGGER " + trigger
                + " AFTER INSERT OR UPDATE OR DELETE ON " + table
                + " FOR EACH ROW EXECUTE FUNCTION public.enqueue_movie_search_change()");
    }
}
