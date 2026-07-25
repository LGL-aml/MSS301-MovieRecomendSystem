package com.movie.userservice.service.impl;

import com.movie.userservice.exception.AppException;
import com.movie.userservice.exception.ErrorCode;
import com.movie.userservice.entity.UserProfile;
import com.movie.userservice.repository.UserProfileRepository;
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
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class AdminRecommendationsServiceImpl implements AdminRecommendationsService {

    private static final ParameterizedTypeReference<Map<String, Object>> MAP_TYPE =
            new ParameterizedTypeReference<>() {};

    private final RestClient.Builder restClientBuilder;
    private final UserProfileRepository userProfileRepository;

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
        return enrichAuditActors(get("/model/audits", Map.of("limit", limit)));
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

    private Map<String, Object> enrichAuditActors(Map<String, Object> response) {
        Object rawItems = response.get("items");
        if (!(rawItems instanceof List<?> items)) {
            return response;
        }

        Set<UUID> accountIds = items.stream()
                .filter(Map.class::isInstance)
                .map(Map.class::cast)
                .map(item -> parseUuid(item.get("actor_id")))
                .filter(java.util.Objects::nonNull)
                .collect(Collectors.toSet());
        Map<UUID, UserProfile> profiles = userProfileRepository.findAllByAccountIdIn(accountIds)
                .stream()
                .collect(Collectors.toMap(UserProfile::getAccountId, Function.identity()));

        List<Map<String, Object>> enriched = new ArrayList<>(items.size());
        for (Object rawItem : items) {
            if (!(rawItem instanceof Map<?, ?> item)) {
                continue;
            }
            Map<String, Object> copy = new LinkedHashMap<>();
            item.forEach((key, value) -> copy.put(String.valueOf(key), value));
            String actorId = String.valueOf(copy.getOrDefault("actor_id", "service"));
            UserProfile profile = profiles.get(parseUuid(actorId));
            if (profile != null) {
                copy.put("actor_name", blankToNull(profile.getFullName()));
                copy.put("actor_email", blankToNull(profile.getEmail()));
                copy.put("actor_type", "user");
            } else if (actorId.equals("service") || actorId.startsWith("system:")) {
                copy.put("actor_name", actorId.equals("service")
                        ? "Hệ thống tự động"
                        : "Hệ thống vận hành");
                copy.put("actor_email", null);
                copy.put("actor_type", "system");
            }
            enriched.add(copy);
        }
        Map<String, Object> result = new HashMap<>(response);
        result.put("items", enriched);
        return result;
    }

    private UUID parseUuid(Object value) {
        try {
            return value == null ? null : UUID.fromString(String.valueOf(value));
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    private String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }
}
