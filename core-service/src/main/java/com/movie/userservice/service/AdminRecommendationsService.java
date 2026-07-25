package com.movie.userservice.service;

import java.util.Map;

public interface AdminRecommendationsService {

    Map<String, Object> getOverview(int windowDays);

    Map<String, Object> getKpi(int windowDays);

    Map<String, Object> getPathMix(int windowDays);

    Map<String, Object> getSignals(int windowDays, String scope, String entityId);

    Map<String, Object> debugHome(String userId, int limit);

    Map<String, Object> debugSimilar(String movieId, int limit);

    Map<String, Object> getModelStatus();

    Map<String, Object> getModelVersions();

    Map<String, Object> getModelAudits(int limit);

    Map<String, Object> getModelTraining();

    Map<String, Object> startModelTraining(String reason, String actorId);

    Map<String, Object> reloadModel(String actorId);

    Map<String, Object> promoteModel(String modelVersion, String reason, String actorId);

    Map<String, Object> rollbackModel(String reason, String actorId);
}
