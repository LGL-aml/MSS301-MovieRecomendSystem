package com.movie.userservice.search;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Repository
@RequiredArgsConstructor
public class MovieSearchRepository {

    private final NamedParameterJdbcTemplate jdbcTemplate;
    private final MovieSearchIndexManager indexManager;
    private final MeterRegistry meterRegistry;

    @Transactional(propagation = Propagation.REQUIRES_NEW, readOnly = true)
    public MovieSearchPage search(MovieSearchQuery query) {
        if (!indexManager.isReady()) {
            throw new SearchIndexUnavailableException();
        }

        Timer.Sample timer = Timer.start(meterRegistry);
        try {
            MapSqlParameterSource parameters = new MapSqlParameterSource()
                    .addValue("keyword", query.keyword())
                    .addValue("limit", query.limit())
                    .addValue("offset", query.offset())
                    .addValue("titleOnly", query.titleOnly());
            StringBuilder filters = new StringBuilder();
            if (!query.categories().isEmpty()) {
                filters.append("""
                         AND EXISTS (
                             SELECT 1
                             FROM movie_category_map mcm
                             JOIN movie_categories category ON category.id = mcm.category_id
                             WHERE mcm.movie_id = movie.id AND category.slug IN (:categories)
                         )
                        """);
                parameters.addValue("categories", query.categories());
            }
            if (query.country() != null) {
                filters.append("""
                         AND EXISTS (
                             SELECT 1
                             FROM movie_country_map mcom
                             JOIN movie_countries country ON country.id = mcom.country_id
                             WHERE mcom.movie_id = movie.id AND country.slug = :country
                         )
                        """);
                parameters.addValue("country", query.country());
            }
            if (query.year() != null) {
                filters.append(" AND movie.release_year = :year\n");
                parameters.addValue("year", query.year());
            }
            if (query.language() != null) {
                filters.append(" AND lower(movie.lang) = lower(:language)\n");
                parameters.addValue("language", query.language());
            }
            if (query.type() != null) {
                filters.append(" AND lower(movie.tmdb_type) = lower(:type)\n");
                parameters.addValue("type", query.type());
            }

            String titleExpression = """
                    public.immutable_unaccent(lower(
                        btrim(
                            coalesce(movie.local_title, '') || ' ' ||
                            coalesce(movie.name, '') || ' ' ||
                            coalesce(movie.origin_name, '')
                        )
                    ))
                    """;
            String sql = """
                    WITH input AS (
                        SELECT
                            websearch_to_tsquery(
                                'simple',
                                public.immutable_unaccent(lower(:keyword))
                            ) AS ts_query,
                            public.immutable_unaccent(lower(:keyword)) AS normalized
                    ), ranked AS (
                        SELECT
                            movie.id,
                            movie.release_year,
                            movie.updated_at,
                            movie.popularity_score,
                            movie.release_rank,
                            (
                                CASE WHEN public.immutable_unaccent(lower(coalesce(movie.local_title, ''))) = input.normalized
                                          OR public.immutable_unaccent(lower(movie.name)) = input.normalized
                                          OR public.immutable_unaccent(lower(movie.origin_name)) = input.normalized
                                     THEN 100.0 ELSE 0.0 END
                                + CASE WHEN __TITLE__ LIKE input.normalized || '%' THEN 35.0 ELSE 0.0 END
                                + ts_rank_cd(movie.search_document, input.ts_query, 32) * 25.0
                                + similarity(__TITLE__, input.normalized) * 12.0
                                + ln(1 + greatest(coalesce(movie.popularity_score, 0), 0)) * 0.05
                            ) AS relevance
                        FROM movies movie
                        CROSS JOIN input
                        WHERE movie.is_visible = true
                          AND (movie.lifecycle_status IS NULL OR movie.lifecycle_status = 'PUBLISHED')
                          AND (movie.availability_start_at IS NULL OR movie.availability_start_at <= CURRENT_TIMESTAMP)
                          AND (movie.availability_end_at IS NULL OR movie.availability_end_at > CURRENT_TIMESTAMP)
                          AND (
                              __TITLE__ % input.normalized
                              OR __TITLE__ LIKE '%' || input.normalized || '%'
                              OR (NOT :titleOnly AND movie.search_document @@ input.ts_query)
                          )
                    __FILTERS__
                    )
                    SELECT id, relevance, count(*) OVER() AS total_count
                    FROM ranked
                    ORDER BY __ORDER__
                    LIMIT :limit OFFSET :offset
                    """
                    .replace("__TITLE__", titleExpression.strip())
                    .replace("__FILTERS__", filters.toString())
                    .replace("__ORDER__", orderBy(query.sortField(), query.sortDirection()));

            List<SearchRow> rows = jdbcTemplate.query(sql, parameters, (resultSet, rowNumber) ->
                    new SearchRow(
                            resultSet.getObject("id", UUID.class),
                            resultSet.getDouble("relevance"),
                            resultSet.getLong("total_count")));
            long total = rows.isEmpty() ? 0 : rows.getFirst().totalCount();
            meterRegistry.counter("lauphim_search_requests_total", "backend", "postgresql", "outcome", "success").increment();
            if (total == 0) {
                meterRegistry.counter("lauphim_search_zero_results_total", "backend", "postgresql").increment();
            }
            return new MovieSearchPage(
                    rows.stream().map(row -> new MovieSearchHit(row.movieId(), row.relevance())).toList(),
                    total,
                    "postgresql",
                    false);
        } catch (RuntimeException exception) {
            meterRegistry.counter("lauphim_search_requests_total", "backend", "postgresql", "outcome", "error").increment();
            throw exception;
        } finally {
            timer.stop(meterRegistry.timer("lauphim.search.duration", "backend", "postgresql"));
        }
    }

    private String orderBy(String field, String direction) {
        String sqlDirection = "asc".equalsIgnoreCase(direction) ? "ASC" : "DESC";
        return switch (field == null ? "relevance" : field.toLowerCase(Locale.ROOT)) {
            case "year" -> "release_year " + sqlDirection + " NULLS LAST, relevance DESC";
            case "popularity" -> "popularity_score " + sqlDirection + ", relevance DESC";
            case "updated" -> "updated_at " + sqlDirection + " NULLS LAST, relevance DESC";
            default -> "relevance DESC, popularity_score DESC, release_rank DESC";
        };
    }

    public record MovieSearchQuery(
            String keyword,
            List<String> categories,
            String country,
            Integer year,
            String language,
            String type,
            int limit,
            int offset,
            String sortField,
            String sortDirection,
            boolean titleOnly,
            boolean semanticAllowed
    ) {
    }

    public record MovieSearchHit(UUID movieId, double score) {
    }

    public record MovieSearchPage(List<MovieSearchHit> hits, long total, String backend, boolean degraded) {
        public MovieSearchPage(List<MovieSearchHit> hits, long total) {
            this(hits, total, "unknown", false);
        }

        public MovieSearchPage asFallback() {
            return new MovieSearchPage(hits, total, backend, true);
        }
    }

    private record SearchRow(UUID movieId, double relevance, long totalCount) {
    }

    public static class SearchIndexUnavailableException extends RuntimeException {
    }
}
