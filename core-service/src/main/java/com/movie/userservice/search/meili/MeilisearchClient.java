package com.movie.userservice.search.meili;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Component
@Slf4j
public class MeilisearchClient {
    private final RestClient restClient;
    private final ObjectMapper objectMapper;
    private final String index;
    private final boolean semanticEnabled;
    private final String semanticEmbedder;
    private final String semanticModel;
    private final String semanticRevision;

    public MeilisearchClient(
            RestClient.Builder builder,
            ObjectMapper objectMapper,
            @Value("${app.search.meilisearch.url}") String baseUrl,
            @Value("${app.search.meilisearch.api-key}") String apiKey,
            @Value("${app.search.meilisearch.index:movies}") String index,
            @Value("${app.search.semantic.enabled:false}") boolean semanticEnabled,
            @Value("${app.search.semantic.embedder:movie-content}") String semanticEmbedder,
            @Value("${app.search.semantic.model:sentence-transformers/paraphrase-multilingual-MiniLM-L12-v2}") String semanticModel,
            @Value("${app.search.semantic.revision:e8f8c211226b894fcb81acc59f3b34ba3efd5f42}") String semanticRevision
    ) {
        RestClient.Builder configured = builder.baseUrl(baseUrl)
                .defaultHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE);
        if (apiKey != null && !apiKey.isBlank()) {
            configured.defaultHeader(HttpHeaders.AUTHORIZATION, "Bearer " + apiKey);
        }
        this.restClient = configured.build();
        this.objectMapper = objectMapper;
        this.index = index;
        this.semanticEnabled = semanticEnabled;
        this.semanticEmbedder = semanticEmbedder;
        this.semanticModel = semanticModel;
        this.semanticRevision = semanticRevision;
    }

    public boolean isHealthy() {
        try {
            JsonNode response = restClient.get().uri("/health").retrieve().body(JsonNode.class);
            return response != null && "available".equals(response.path("status").asText());
        } catch (RuntimeException exception) {
            return false;
        }
    }

    public boolean isIndexReady(long expectedDocuments) {
        try {
            JsonNode stats = restClient.get()
                    .uri("/indexes/{index}/stats", index)
                    .retrieve()
                    .body(JsonNode.class);
            if (stats == null || stats.path("isIndexing").asBoolean(true)) {
                return false;
            }
            long documents = stats.path("numberOfDocuments").asLong(-1L);
            if (documents != expectedDocuments) {
                return false;
            }
            if (documents > 0) {
                JsonNode sample = restClient.get()
                        .uri("/indexes/{index}/documents?limit=1&fields=is_publicly_available", index)
                        .retrieve()
                        .body(JsonNode.class);
                JsonNode first = sample == null ? null : sample.path("results").path(0);
                if (first == null || !first.has("is_publicly_available")) {
                    return false;
                }
            }
            return !semanticEnabled
                    || stats.path("numberOfEmbeddedDocuments").asLong(-1L) == documents;
        } catch (RuntimeException exception) {
            return false;
        }
    }

    public void ensureIndexAndSettings() {
        ensureIndex();
        applySettings();
    }

    private void ensureIndex() {
        if (!indexExists()) {
            task(restClient.post()
                    .uri("/indexes")
                    .body(Map.of("uid", index, "primaryKey", "id"))
                    .retrieve()
                    .body(JsonNode.class));
        }
    }

    private void applySettings() {
        Map<String, Object> settings = new LinkedHashMap<>();
        settings.put("searchableAttributes", List.of(
                        "title", "local_title", "original_title", "actors", "directors",
                        "category_names", "category_slugs", "country_names", "content"));
        settings.put("displayedAttributes", List.of(
                        "id", "slug", "title", "local_title", "original_title", "year", "quality",
                        "poster_url", "category_slugs", "country_slugs", "language", "type",
                        "popularity_score", "release_rank", "updated_at", "is_visible", "is_publicly_available"));
        settings.put("filterableAttributes", List.of(
                "is_visible", "is_publicly_available", "category_slugs", "country_slugs", "year", "language", "type"));
        settings.put("sortableAttributes", List.of("year", "popularity_score", "release_rank", "updated_at"));
        settings.put("rankingRules", List.of(
                        "words", "typo", "proximity", "attribute", "exactness",
                        "popularity_score:desc", "release_rank:desc", "sort"));
        settings.put("synonyms", Map.of(
                        "phim bộ", List.of("series", "tv show"),
                        "phim lẻ", List.of("movie", "single"),
                        "hoạt hình", List.of("anime", "animation")));
        if (semanticEnabled) {
            settings.put("embedders", Map.of(
                    semanticEmbedder, Map.of(
                            "source", "huggingFace",
                            "model", semanticModel,
                            "revision", semanticRevision,
                            "pooling", "useModel",
                            "documentTemplate", """
                                    {% if doc.title %}Tiêu đề: {{ doc.title }}. {% endif %}
                                    {% if doc.local_title %}Tên Việt: {{ doc.local_title }}. {% endif %}
                                    {% if doc.original_title %}Tên gốc: {{ doc.original_title }}. {% endif %}
                                    {% if doc.category_names %}Thể loại: {{ doc.category_names }}. {% endif %}
                                    {% if doc.country_names %}Quốc gia: {{ doc.country_names }}. {% endif %}
                                    {% if doc.actors %}Diễn viên: {{ doc.actors }}. {% endif %}
                                    {% if doc.directors %}Đạo diễn: {{ doc.directors }}. {% endif %}
                                    {% if doc.content %}Nội dung: {{ doc.content | truncatewords: 60 }}{% endif %}
                                    """)));
        }
        task(request("PATCH", "/indexes/" + index + "/settings", settings));
    }

    private boolean indexExists() {
        try {
            restClient.get().uri("/indexes/" + index).retrieve().toBodilessEntity();
            return true;
        } catch (RestClientResponseException exception) {
            if (exception.getStatusCode().value() == 404) {
                return false;
            }
            throw unavailable("Could not inspect Meilisearch index", exception);
        } catch (RuntimeException exception) {
            throw unavailable("Could not inspect Meilisearch index", exception);
        }
    }

    public void rebuild(List<MovieSearchDocument> documents) {
        ensureIndex();
        // Clear before installing/changing an embedder. Otherwise Meilisearch
        // embeds the old corpus once for the settings task and again after the
        // full replacement.
        task(request("DELETE", "/indexes/" + index + "/documents", null));
        applySettings();
        upsert(documents);
    }

    public void upsert(List<MovieSearchDocument> documents) {
        if (documents.isEmpty()) {
            return;
        }
        task(request("POST", "/indexes/" + index + "/documents?primaryKey=id", documents));
    }

    public void delete(String id) {
        task(request("DELETE", "/indexes/" + index + "/documents/" + id, null));
    }

    public JsonNode search(Map<String, Object> request) {
        try {
            JsonNode response = restClient.post()
                    .uri("/indexes/" + index + "/search")
                    .body(request)
                    .retrieve()
                    .body(JsonNode.class);
            if (response == null) {
                throw new MeilisearchUnavailableException("Meilisearch returned an empty response");
            }
            return response;
        } catch (MeilisearchUnavailableException exception) {
            throw exception;
        } catch (RuntimeException exception) {
            throw unavailable("Meilisearch query failed", exception);
        }
    }

    private JsonNode request(String method, String uri, Object body) {
        try {
            RestClient.RequestBodySpec request = restClient.method(org.springframework.http.HttpMethod.valueOf(method))
                    .uri(uri);
            if (body != null) {
                request.body(body);
            }
            return request.retrieve().body(JsonNode.class);
        } catch (RuntimeException exception) {
            throw unavailable("Meilisearch request failed: " + method + " " + uri, exception);
        }
    }

    private void task(JsonNode response) {
        if (response == null || !response.has("taskUid")) {
            return;
        }
        long taskUid = response.path("taskUid").asLong();
        // First-time local HuggingFace setup downloads the model and embeds the
        // complete catalog, which can legitimately take several minutes on CPU.
        Instant deadline = Instant.now().plus(Duration.ofMinutes(20));
        while (Instant.now().isBefore(deadline)) {
            JsonNode status;
            try {
                status = restClient.get().uri("/tasks/{taskUid}", taskUid).retrieve().body(JsonNode.class);
            } catch (RuntimeException exception) {
                throw unavailable("Could not poll Meilisearch task " + taskUid, exception);
            }
            String state = status == null ? "" : status.path("status").asText();
            if ("succeeded".equals(state)) {
                return;
            }
            if ("failed".equals(state) || "canceled".equals(state)) {
                throw new MeilisearchUnavailableException(
                        "Meilisearch task " + taskUid + " " + state + ": "
                                + (status == null ? "unknown" : status.path("error").toString()));
            }
            try {
                Thread.sleep(200);
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                throw new MeilisearchUnavailableException("Interrupted while polling Meilisearch task", exception);
            }
        }
        throw new MeilisearchUnavailableException("Timed out waiting for Meilisearch task " + taskUid);
    }

    private MeilisearchUnavailableException unavailable(String message, RuntimeException cause) {
        log.warn("{}: {}", message, cause.getMessage());
        return new MeilisearchUnavailableException(message, cause);
    }
}
