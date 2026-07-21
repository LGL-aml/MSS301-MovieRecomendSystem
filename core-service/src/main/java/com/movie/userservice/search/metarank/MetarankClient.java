package com.movie.userservice.search.metarank;

import com.fasterxml.jackson.databind.JsonNode;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Component
@Slf4j
public class MetarankClient {
    private static final String RANKING_TOPIC = "search.ranking";
    private static final String INTERACTION_TOPIC = "search.interaction";

    private final RestClient restClient;
    private final KafkaTemplate<String, Object> kafkaTemplate;
    private final MeterRegistry meterRegistry;
    private final boolean enabled;
    private final String model;

    public MetarankClient(
            RestClient.Builder builder,
            KafkaTemplate<String, Object> kafkaTemplate,
            MeterRegistry meterRegistry,
            @Value("${app.search.metarank.url:http://localhost:8084}") String baseUrl,
            @Value("${app.search.metarank.enabled:false}") boolean enabled,
            @Value("${app.search.metarank.model:search}") String model,
            @Value("${app.search.metarank.timeout-ms:350}") int timeoutMs
    ) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(timeoutMs);
        requestFactory.setReadTimeout(timeoutMs);
        this.restClient = builder.baseUrl(baseUrl)
                .requestFactory(requestFactory)
                .defaultHeader("Content-Type", MediaType.APPLICATION_JSON_VALUE)
                .build();
        this.kafkaTemplate = kafkaTemplate;
        this.meterRegistry = meterRegistry;
        this.enabled = enabled;
        this.model = model;
    }

    public RerankResult rerank(
            UUID requestId,
            String query,
            UUID userId,
            String sessionId,
        List<Candidate> candidates
    ) {
        if (!enabled || candidates.size() < 2) {
            return new RerankResult(candidates, "meilisearch");
        }

        Timer.Sample timer = Timer.start(meterRegistry);
        try {
            JsonNode response = restClient.post()
                    .uri("/rank/{model}", model)
                    .body(rankingPayload(requestId, query, userId, sessionId, candidates, false))
                    .retrieve()
                    .body(JsonNode.class);
            if (response == null || !response.path("items").isArray()) {
                throw new IllegalStateException("Metarank returned an invalid response");
            }

            Map<String, Candidate> bySlug = new HashMap<>();
            candidates.forEach(candidate -> bySlug.put(candidate.slug(), candidate));
            List<Candidate> reranked = new ArrayList<>();
            response.path("items").forEach(item -> {
                Candidate candidate = bySlug.remove(item.path("item").asText());
                if (candidate != null) {
                    reranked.add(candidate);
                }
            });
            candidates.stream().filter(candidate -> bySlug.containsKey(candidate.slug())).forEach(reranked::add);
            if (reranked.size() != candidates.size()) {
                throw new IllegalStateException("Metarank response lost candidates");
            }
            meterRegistry.counter("lauphim_search_metarank_total", "outcome", "applied").increment();
            return new RerankResult(reranked, "metarank");
        } catch (RuntimeException exception) {
            meterRegistry.counter("lauphim_search_metarank_total", "outcome", "fallback").increment();
            log.warn("Metarank unavailable; preserving Meilisearch order: {}", exception.getMessage());
            return new RerankResult(candidates, "meilisearch-fallback");
        } finally {
            timer.stop(meterRegistry.timer("lauphim.search.metarank.duration"));
        }
    }

    @Async
    public void recordRanking(
            UUID requestId,
            String query,
            UUID userId,
            String sessionId,
            List<Candidate> candidates,
            String decision
    ) {
        if (requestId == null || candidates.isEmpty()) {
            return;
        }
        Map<String, Object> event = rankingPayload(requestId, query, userId, sessionId, candidates, true);
        event.put("event", "ranking");
        addField(event, "decision", decision);
        kafkaTemplate.send(RANKING_TOPIC, requestId.toString(), event);
        if (enabled) {
            feedback(event, "ranking");
        }
    }

    @Async
    public void recordInteraction(
            UUID rankingId,
            String movieSlug,
            String type,
            UUID userId,
            String sessionId,
            String query,
            Integer position
    ) {
        if (rankingId == null) {
            return;
        }
        Map<String, Object> event = new LinkedHashMap<>();
        event.put("event", "interaction");
        event.put("id", UUID.randomUUID().toString());
        event.put("ranking", rankingId.toString());
        event.put("timestamp", Instant.now().toEpochMilli());
        event.put("type", type);
        event.put("item", movieSlug);
        optionalIdentity(event, userId, sessionId);
        List<Map<String, Object>> fields = new ArrayList<>();
        if (query != null && !query.isBlank()) fields.add(field("query", query));
        if (position != null) fields.add(field("position", position));
        fields.add(field("dataset", "live"));
        event.put("fields", fields);
        kafkaTemplate.send(INTERACTION_TOPIC, rankingId.toString(), event);
        if (enabled) {
            feedback(event, "interaction");
        }
    }

    private Map<String, Object> rankingPayload(
            UUID requestId,
            String query,
            UUID userId,
            String sessionId,
            List<Candidate> candidates,
            boolean liveEvent
    ) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("id", requestId.toString());
        payload.put("timestamp", Instant.now().toEpochMilli());
        optionalIdentity(payload, userId, sessionId);
        List<Map<String, Object>> fields = new ArrayList<>();
        fields.add(field("query", query));
        fields.add(field("source", "search"));
        fields.add(field("dataset", liveEvent ? "live" : "inference"));
        payload.put("fields", fields);
        payload.put("items", candidates.stream().map(candidate -> Map.of(
                "id", candidate.slug(),
                "fields", List.of(
                        field("relevancy", candidate.relevancy()),
                        field("popularity", candidate.popularity()),
                        field("release_rank", candidate.releaseRank()),
                        field("release_year", candidate.releaseYear() == null ? 0 : candidate.releaseYear()))
        )).toList());
        return payload;
    }

    @SuppressWarnings("unchecked")
    private void addField(Map<String, Object> event, String name, Object value) {
        ((List<Map<String, Object>>) event.get("fields")).add(field(name, value));
    }

    private void optionalIdentity(Map<String, Object> payload, UUID userId, String sessionId) {
        if (userId != null) payload.put("user", userId.toString());
        if (sessionId != null && !sessionId.isBlank()) payload.put("session", sessionId);
    }

    private Map<String, Object> field(String name, Object value) {
        return Map.of("name", name, "value", value);
    }

    private void feedback(Map<String, Object> event, String type) {
        try {
            restClient.post().uri("/feedback").body(event).retrieve().toBodilessEntity();
            meterRegistry.counter("lauphim_search_attribution_total", "event", type, "outcome", "accepted")
                    .increment();
        } catch (RuntimeException exception) {
            meterRegistry.counter("lauphim_search_attribution_total", "event", type, "outcome", "failed")
                    .increment();
            log.warn("Metarank {} feedback failed: {}", type, exception.getMessage());
        }
    }

    public record Candidate(String slug, double relevancy, int popularity, int releaseRank, Integer releaseYear) {
    }

    public record RerankResult(List<Candidate> candidates, String source) {
    }
}
