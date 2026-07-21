package com.movie.userservice.service;

import com.fasterxml.jackson.databind.JsonNode;
import io.micrometer.core.instrument.MeterRegistry;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.ArrayList;
import java.util.List;

@Component
@Slf4j
public class RecommendationTrendingClient {
    private final RestClient restClient;
    private final MeterRegistry meterRegistry;
    private final String apiToken;

    public RecommendationTrendingClient(
            RestClient.Builder builder,
            MeterRegistry meterRegistry,
            @Value("${app.recommendation.base-url:http://localhost:8000}") String baseUrl,
            @Value("${app.recommendation.api-token:}") String apiToken,
            @Value("${app.recommendation.trending-timeout-ms:800}") int timeoutMs
    ) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(timeoutMs);
        requestFactory.setReadTimeout(timeoutMs);
        this.restClient = builder.baseUrl(baseUrl).requestFactory(requestFactory).build();
        this.meterRegistry = meterRegistry;
        this.apiToken = apiToken;
    }

    public List<TrendingSignal> getSignals(int limit, int windowDays) {
        try {
            RestClient.RequestHeadersSpec<?> request = restClient.get()
                    .uri(uri -> uri.path("/recommendations/trending/signals")
                            .queryParam("limit", limit)
                            .queryParam("window_days", windowDays)
                            .build());
            if (apiToken != null && !apiToken.isBlank()) {
                request = request.header("Authorization", "Bearer " + apiToken);
            }
            JsonNode response = request.retrieve().body(JsonNode.class);
            List<TrendingSignal> signals = new ArrayList<>();
            if (response != null && response.path("items").isArray()) {
                for (JsonNode item : response.path("items")) {
                    String movieId = item.path("movie_id").asText("");
                    if (!movieId.isBlank()) {
                        signals.add(new TrendingSignal(movieId, item.path("score").asDouble(0.0)));
                    }
                }
            }
            meterRegistry.counter("lauphim_home_trending_requests_total", "outcome", "success").increment();
            return signals;
        } catch (RuntimeException exception) {
            meterRegistry.counter("lauphim_home_trending_requests_total", "outcome", "fallback").increment();
            log.warn("Behavioral trending unavailable; catalog fallback remains active: {}", exception.getMessage());
            return List.of();
        }
    }

    public record TrendingSignal(String movieId, double score) {
    }
}
