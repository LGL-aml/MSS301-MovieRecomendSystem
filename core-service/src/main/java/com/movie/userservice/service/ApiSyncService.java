package com.movie.userservice.service;

import java.util.UUID;

public interface ApiSyncService {
    void executeSyncAsync(UUID syncRunId, Boolean fetchDetails);
    
    void syncSingleMovieBySlug(String slug);
}
