package com.movie.userservice.service.impl;

import com.movie.userservice.exception.AppException;
import com.movie.userservice.exception.ErrorCode;
import com.movie.userservice.service.AdminRecommendationsService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.util.UriComponentsBuilder;

import java.util.Map;

@Service
@RequiredArgsConstructor
@Slf4j
public class AdminRecommendationsServiceImpl implements AdminRecommendationsService {

    private static final ParameterizedTypeReference<Map<String, Object>> MAP_TYPE =
            new ParameterizedTypeReference<>() {};

    private final RestClient.Builder restClientBuilder;

    @Value("${app.recommendation.base-url:http://localhost:8000}")
    private String recommendationBaseUrl;

    @Value("${app.recommendation.api-token:}")
    private String apiToken;

    @Override
    public Map<String, Object> getOverview(int windowDays) {
        return get("/recommendations/ops/overview", Map.of("window_days", windowDays));
    }

    @Override
    public Map<String, Object> getKpi(int windowDays) {
        return get("/recommendations/ops/kpi", Map.of("window_days", windowDays));
    }

    @Override
    public Map<String, Object> getPathMix(int windowDays) {
        return get("/recommendations/ops/path-mix", Map.of("window_days", windowDays));
    }

    @Override
    public Map<String, Object> getSignals(int windowDays, String scope, String entityId) {
        Map<String, Object> params = new java.util.HashMap<>();
        params.put("window_days", windowDays);
        params.put("scope", scope);
        if (entityId != null && !entityId.isBlank()) {
            params.put("entity_id", entityId);
        }
        return get("/recommendations/ops/signals", params);
    }

    @Override
    public Map<String, Object> debugHome(String userId, int limit) {
        return get("/recommendations/ops/debug/home", Map.of(
                "user_id", userId,
                "limit", limit
        ));
    }

    @Override
    public Map<String, Object> debugSimilar(String movieId, int limit) {
        return get("/recommendations/ops/debug/similar", Map.of(
                "movie_id", movieId,
                "limit", limit
        ));
    }

    @Override
    public Map<String, Object> getModelStatus() {
        return get("/model/status", Map.of());
    }

    @Override
    public Map<String, Object> getModelVersions() {
        return get("/model/versions", Map.of());
    }

    @Override
    public Map<String, Object> getModelAudits(int limit) {
        return get("/model/audits", Map.of("limit", limit));
    }

    @Override
    public Map<String, Object> getModelTraining() {
        return get("/model/training", Map.of());
    }

    @Override
    public Map<String, Object> startModelTraining(String reason, String actorId) {
        return post("/model/training", Map.of("reason", reason), actorId);
    }

    @Override
    public Map<String, Object> reloadModel(String actorId) {
        return post("/model/reload", Map.of(), actorId);
    }

    @Override
    public Map<String, Object> promoteModel(
            String modelVersion,
            String reason,
            String actorId) {
        return post("/model/promote", Map.of(
                "model_version", modelVersion,
                "reason", reason
        ), actorId);
    }

    @Override
    public Map<String, Object> rollbackModel(String reason, String actorId) {
        return post("/model/rollback", Map.of("reason", reason), actorId);
    }

    private Map<String, Object> get(String path, Map<String, ?> queryParams) {
        try {
            UriComponentsBuilder builder = UriComponentsBuilder.fromPath(path);
            queryParams.forEach(builder::queryParam);
            String uri = builder.build().encode().toUriString();

            Map<String, Object> body = authorizedClient()
                    .get()
                    .uri(uri)
                    .retrieve()
                    .body(MAP_TYPE);
            return body != null ? body : Map.of();
        } catch (RestClientException exception) {
            log.error("Recommendation ops GET {} failed: {}", path, exception.getMessage());
            throw new AppException(ErrorCode.RECOMMENDATION_SERVICE_UNAVAILABLE);
        }
    }

    private Map<String, Object> post(String path, Map<String, ?> requestBody, String actorId) {
        try {
            Map<String, Object> body = authorizedClient()
                    .post()
                    .uri(path)
                    .header("X-Actor-Id", actorId)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(requestBody)
                    .retrieve()
                    .body(MAP_TYPE);
            return body != null ? body : Map.of();
        } catch (RestClientException exception) {
            log.error("Recommendation ops POST {} failed: {}", path, exception.getMessage());
            throw new AppException(ErrorCode.RECOMMENDATION_SERVICE_UNAVAILABLE);
        }
    }

    private RestClient authorizedClient() {
        RestClient.Builder builder = restClientBuilder.baseUrl(recommendationBaseUrl);
        if (apiToken != null && !apiToken.isBlank()) {
            builder = builder.defaultHeader("Authorization", "Bearer " + apiToken);
        }
        return builder.build();
    }
}
