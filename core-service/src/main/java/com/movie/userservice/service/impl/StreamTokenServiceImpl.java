package com.movie.userservice.service.impl;

import com.movie.userservice.dto.request.StreamTokenRequest;
import com.movie.userservice.dto.response.StreamTokenResponse;
import com.movie.userservice.entity.Episode;
import com.movie.userservice.exception.AppException;
import com.movie.userservice.exception.ErrorCode;
import com.movie.userservice.repository.EpisodeRepository;
import com.movie.userservice.service.StreamTokenService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@Service
@RequiredArgsConstructor
@Slf4j
public class StreamTokenServiceImpl implements StreamTokenService {

    private final EpisodeRepository episodeRepository;

    private static final long OTT_TTL_MS = 15 * 60 * 1000; // 15 minutes
    private static final long SESSION_TTL_MS = 3 * 60 * 60 * 1000; // 3 hours

    @Value("${app.stream.base-url:http://localhost:8080/api/stream}")
    private String streamBaseUrl;

    private final Map<String, OttInfo> ottStore = new ConcurrentHashMap<>();
    private final Map<String, SessionInfo> sessionStore = new ConcurrentHashMap<>();

    private record OttInfo(String m3u8Url, long expiresAt) {
    }

    private record SessionInfo(String remoteBaseUrl, long expiresAt) {
    }

    @Override
    public StreamTokenResponse generateToken(StreamTokenRequest request) {
        String m3u8Url = null;

        if (request.getEpisodeId() == null || request.getEpisodeId().isBlank()) {
            throw new AppException(ErrorCode.RESOURCE_NOT_FOUND);
        }

        try {
            UUID episodeUuid = UUID.fromString(request.getEpisodeId());
            Optional<Episode> episodeOpt = episodeRepository.findById(episodeUuid);
            if (episodeOpt.isPresent() && episodeOpt.get().isActive()
                    && episodeOpt.get().getSourceM3u8Link() != null) {
                m3u8Url = episodeOpt.get().getSourceM3u8Link();
            } else {
                throw new AppException(ErrorCode.RESOURCE_NOT_FOUND);
            }
        } catch (IllegalArgumentException e) {
            log.error("Invalid episode UUID: {}", request.getEpisodeId());
            throw new AppException(ErrorCode.RESOURCE_NOT_FOUND);
        }

        if (m3u8Url == null || m3u8Url.isBlank()) {
            throw new AppException(ErrorCode.RESOURCE_NOT_FOUND);
        }

        return generateTokenFromSourceUrl(m3u8Url);
    }

    @Override
    public StreamTokenResponse generateTokenFromSourceUrl(String m3u8Url) {
        if (m3u8Url == null || m3u8Url.isBlank()) {
            throw new AppException(ErrorCode.RESOURCE_NOT_FOUND);
        }

        // Validate that m3u8Url is a proper HTTP/HTTPS URL
        if (!m3u8Url.startsWith("http://") && !m3u8Url.startsWith("https://")) {
            log.error("Invalid m3u8 URL (not an HTTP/HTTPS URL): {}", m3u8Url);
            throw new AppException(ErrorCode.RESOURCE_NOT_FOUND);
        }

        String token = UUID.randomUUID().toString().replace("-", "");
        long expiresAt = System.currentTimeMillis() + OTT_TTL_MS;
        ottStore.put(token, new OttInfo(m3u8Url, expiresAt));

        log.debug("Generated OTT token {} for URL {}", token, m3u8Url);

        String streamUrl = normalizedStreamBaseUrl() + "/watch.m3u8?token=" + token;
        return new StreamTokenResponse(token, streamUrl);
    }

    @Override
    public String useToken(String token) {
        OttInfo info = ottStore.get(token);
        if (info == null) {
            return null;
        }

        // Always remove token on first use attempt, regardless of whether it's expired
        // or not
        ottStore.remove(token);

        if (System.currentTimeMillis() > info.expiresAt()) {
            log.warn("OTT token {} has expired", token);
            return null;
        }

        return info.m3u8Url();
    }

    @Override
    public void registerSession(String sessionId, String remoteBaseUrl) {
        long expiresAt = System.currentTimeMillis() + SESSION_TTL_MS;
        sessionStore.put(sessionId, new SessionInfo(remoteBaseUrl, expiresAt));
        log.info("Registered stream session {} with remote base URL {}", sessionId, remoteBaseUrl);
    }

    @Override
    public String getRemoteBaseUrl(String sessionId) {
        SessionInfo info = sessionStore.get(sessionId);
        if (info == null) {
            return null;
        }

        if (System.currentTimeMillis() > info.expiresAt()) {
            sessionStore.remove(sessionId);
            log.warn("Stream session {} has expired", sessionId);
            return null;
        }

        return info.remoteBaseUrl();
    }

    @Override
    public boolean isSessionValid(String sessionId) {
        return getRemoteBaseUrl(sessionId) != null;
    }

    @Scheduled(fixedDelay = 60000)
    public void cleanExpiredEntries() {
        long now = System.currentTimeMillis();

        ottStore.entrySet().removeIf(entry -> {
            boolean expired = now > entry.getValue().expiresAt();
            if (expired) {
                log.debug("Evicted expired OTT token: {}", entry.getKey());
            }
            return expired;
        });

        sessionStore.entrySet().removeIf(entry -> {
            boolean expired = now > entry.getValue().expiresAt();
            if (expired) {
                log.debug("Evicted expired stream session: {}", entry.getKey());
            }
            return expired;
        });
    }

    private String normalizedStreamBaseUrl() {
        if (streamBaseUrl == null || streamBaseUrl.isBlank()) {
            return "http://localhost:8080/api/stream";
        }
        return streamBaseUrl.endsWith("/") ? streamBaseUrl.substring(0, streamBaseUrl.length() - 1) : streamBaseUrl;
    }
}
