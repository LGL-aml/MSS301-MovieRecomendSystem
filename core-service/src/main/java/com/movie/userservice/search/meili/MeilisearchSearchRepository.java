package com.movie.userservice.search.meili;

import com.fasterxml.jackson.databind.JsonNode;
import com.movie.userservice.search.MovieSearchRepository.MovieSearchHit;
import com.movie.userservice.search.MovieSearchRepository.MovieSearchPage;
import com.movie.userservice.search.MovieSearchRepository.MovieSearchQuery;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

@Repository
@RequiredArgsConstructor
public class MeilisearchSearchRepository {
    private final MeilisearchClient client;
    private final MeilisearchIndexManager indexManager;
    private final MeterRegistry meterRegistry;

    @Value("${app.search.meilisearch.ranking-score-threshold:0.20}")
    private double rankingScoreThreshold;

    @Value("${app.search.semantic.enabled:false}")
    private boolean semanticEnabled;

    @Value("${app.search.semantic.ratio:0.25}")
    private double semanticRatio;

    @Value("${app.search.semantic.embedder:movie-content}")
    private String semanticEmbedder;

    public MovieSearchPage search(MovieSearchQuery query) {
        if (!indexManager.isReady()) {
            throw new MeilisearchUnavailableException("Meilisearch index is not ready");
        }
        Timer.Sample timer = Timer.start(meterRegistry);
        try {
            Map<String, Object> request = new LinkedHashMap<>();
            request.put("q", query.keyword());
            request.put("limit", query.limit());
            request.put("offset", query.offset());
            request.put("filter", filters(query));
            request.put("attributesToRetrieve", List.of("id"));
            request.put("showRankingScore", true);
            request.put("rankingScoreThreshold", rankingScoreThreshold);
            if (semanticEnabled && query.semanticAllowed() && !query.keyword().isBlank()) {
                request.put("hybrid", Map.of(
                        "semanticRatio", Math.max(0.0, Math.min(1.0, semanticRatio)),
                        "embedder", semanticEmbedder));
            }
            if (query.titleOnly()) {
                request.put("attributesToSearchOn", List.of("title", "local_title", "original_title"));
            }
            List<String> sort = sort(query.sortField(), query.sortDirection());
            if (!sort.isEmpty()) {
                request.put("sort", sort);
            }

            JsonNode response = client.search(request);
            List<MovieSearchHit> hits = new ArrayList<>();
            response.path("hits").forEach(hit -> hits.add(new MovieSearchHit(
                    UUID.fromString(hit.path("id").asText()),
                    hit.path("_rankingScore").asDouble())));
            long total = response.path("estimatedTotalHits").asLong(hits.size());
            meterRegistry.counter("lauphim_search_requests_total", "backend", "meilisearch", "outcome", "success")
                    .increment();
            if (total == 0) {
                meterRegistry.counter("lauphim_search_zero_results_total", "backend", "meilisearch").increment();
            }
            return new MovieSearchPage(hits, total, "meilisearch", false);
        } catch (RuntimeException exception) {
            indexManager.markUnavailable(exception);
            meterRegistry.counter("lauphim_search_requests_total", "backend", "meilisearch", "outcome", "error")
                    .increment();
            throw exception instanceof MeilisearchUnavailableException
                    ? exception
                    : new MeilisearchUnavailableException("Meilisearch query failed", exception);
        } finally {
            timer.stop(meterRegistry.timer("lauphim.search.duration", "backend", "meilisearch"));
        }
    }

    private String filters(MovieSearchQuery query) {
        List<String> filters = new ArrayList<>();
        filters.add("is_publicly_available = true");
        if (!query.categories().isEmpty()) {
            String categories = query.categories().stream()
                    .map(this::quoted)
                    .collect(java.util.stream.Collectors.joining(", "));
            filters.add("category_slugs IN [" + categories + "]");
        }
        if (query.country() != null) {
            filters.add("country_slugs = " + quoted(query.country()));
        }
        if (query.year() != null) {
            filters.add("year = " + query.year());
        }
        if (query.language() != null) {
            filters.add("language = " + quoted(query.language()));
        }
        if (query.type() != null) {
            filters.add("type = " + quoted(query.type()));
        }
        return String.join(" AND ", filters);
    }

    private List<String> sort(String field, String direction) {
        String suffix = "asc".equalsIgnoreCase(direction) ? ":asc" : ":desc";
        return switch (field == null ? "relevance" : field.toLowerCase(Locale.ROOT)) {
            case "year" -> List.of("year" + suffix);
            case "popularity" -> List.of("popularity_score" + suffix);
            case "updated" -> List.of("updated_at" + suffix);
            default -> List.of();
        };
    }

    private String quoted(String value) {
        return "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }
}
