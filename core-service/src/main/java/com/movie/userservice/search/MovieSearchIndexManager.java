package com.movie.userservice.search;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Creates the PostgreSQL hybrid-search index after Hibernate has materialised
 * the catalog tables. The generated tsvector remains synchronized on every
 * movie insert/update, so there is no external indexing queue to drift.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class MovieSearchIndexManager implements ApplicationRunner {

    private final JdbcTemplate jdbcTemplate;
    private final MeterRegistry meterRegistry;
    private final AtomicBoolean ready = new AtomicBoolean(false);

    @Value("${app.search.index-enabled:true}")
    private boolean indexEnabled;

    @Override
    public void run(ApplicationArguments args) {
        Gauge.builder("lauphim_search_index_ready", ready, value -> value.get() ? 1.0 : 0.0)
                .description("Whether the PostgreSQL movie hybrid-search index is ready")
                .register(meterRegistry);
        if (!indexEnabled) {
            log.warn("Movie hybrid-search index is disabled; using catalog fallback search");
            return;
        }

        try {
            jdbcTemplate.execute("CREATE EXTENSION IF NOT EXISTS unaccent");
            jdbcTemplate.execute("CREATE EXTENSION IF NOT EXISTS pg_trgm");
            jdbcTemplate.execute("""
                    CREATE OR REPLACE FUNCTION public.immutable_unaccent(input text)
                    RETURNS text
                    LANGUAGE sql
                    IMMUTABLE
                    PARALLEL SAFE
                    STRICT
                    AS $$ SELECT public.unaccent('public.unaccent', input) $$
                    """);
            jdbcTemplate.execute("""
                    ALTER TABLE movies
                    ADD COLUMN IF NOT EXISTS search_document tsvector
                    GENERATED ALWAYS AS (
                        setweight(to_tsvector('simple', public.immutable_unaccent(coalesce(local_title, ''))), 'A') ||
                        setweight(to_tsvector('simple', public.immutable_unaccent(coalesce(name, ''))), 'A') ||
                        setweight(to_tsvector('simple', public.immutable_unaccent(coalesce(origin_name, ''))), 'A') ||
                        setweight(to_tsvector('simple', public.immutable_unaccent(coalesce(actor, ''))), 'B') ||
                        setweight(to_tsvector('simple', public.immutable_unaccent(coalesce(director, ''))), 'B') ||
                        setweight(to_tsvector('simple', public.immutable_unaccent(coalesce(content, ''))), 'D')
                    ) STORED
                    """);
            jdbcTemplate.execute("""
                    CREATE INDEX IF NOT EXISTS idx_movies_search_document
                    ON movies USING GIN (search_document)
                    """);
            jdbcTemplate.execute("""
                    CREATE INDEX IF NOT EXISTS idx_movies_search_titles_trgm
                    ON movies USING GIN (
                        public.immutable_unaccent(lower(
                            btrim(
                                coalesce(local_title, '') || ' ' ||
                                coalesce(name, '') || ' ' ||
                                coalesce(origin_name, '')
                            )
                        )) gin_trgm_ops
                    )
                    """);
            ready.set(true);
            log.info("PostgreSQL movie hybrid-search index is ready");
        } catch (RuntimeException exception) {
            ready.set(false);
            log.error("Could not initialize movie search index; fallback search remains available", exception);
        }
    }

    public boolean isReady() {
        return ready.get();
    }
}
