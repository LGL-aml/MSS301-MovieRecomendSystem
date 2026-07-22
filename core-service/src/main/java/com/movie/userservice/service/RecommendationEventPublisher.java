package com.movie.userservice.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class RecommendationEventPublisher {

    private final RestClient.Builder restClientBuilder;

    @Value("${app.recommendation.base-url:http://localhost:8000}")
    private String recommendationBaseUrl;

    @Value("${app.recommendation.api-token:}")
    private String apiToken;

    @Async
    public void publish(
            UUID accountId,
            String movieSlug,
            String eventType,
            Double progress,
            Integer watchDurationSeconds,
            String sessionId,
            Integer rating
    ) {
        // Anonymous search attribution is handled by Metarank. The recommender API
        // requires a durable account id, so do not fabricate one here.
        if (accountId == null) {
            return;
        }
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("user_id", accountId.toString());
        payload.put("movie_id", movieSlug);
        payload.put("event_type", eventType);
        if (progress != null) payload.put("progress", progress);
        if (watchDurationSeconds != null) payload.put("watch_duration_seconds", watchDurationSeconds);
        if (sessionId != null && !sessionId.isBlank()) payload.put("session_id", sessionId);
        if (rating != null) payload.put("rating", rating);

        try {
            RestClient.RequestBodySpec request = restClientBuilder
                    .baseUrl(recommendationBaseUrl)
                    .build()
                    .post()
                    .uri("/events");
            if (apiToken != null && !apiToken.isBlank()) {
                request.header("Authorization", "Bearer " + apiToken);
            }
            request.body(payload).retrieve().toBodilessEntity();
        } catch (RuntimeException exception) {
            log.warn("Recommendation event delivery failed: type={}, user={}, movie={}: {}",
                    eventType, accountId, movieSlug, exception.getMessage());
        }
    }

    public void publish(UUID accountId, String movieSlug, String eventType) {
        publish(accountId, movieSlug, eventType, null, null, null, null);
    }
}
