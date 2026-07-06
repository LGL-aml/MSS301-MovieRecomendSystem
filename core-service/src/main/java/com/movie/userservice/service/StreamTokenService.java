package com.movie.userservice.service;

import com.movie.userservice.dto.request.StreamTokenRequest;
import com.movie.userservice.dto.response.StreamTokenResponse;

public interface StreamTokenService {
    StreamTokenResponse generateToken(StreamTokenRequest request);
    String useToken(String token);
    void registerSession(String sessionId, String remoteBaseUrl);
    String getRemoteBaseUrl(String sessionId);
    boolean isSessionValid(String sessionId);
}
