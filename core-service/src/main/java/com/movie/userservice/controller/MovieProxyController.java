package com.movie.userservice.controller;

import com.movie.userservice.dto.request.StreamTokenRequest;
import com.movie.userservice.dto.response.ApiResponse;
import com.movie.userservice.dto.response.StreamTokenResponse;
import com.movie.userservice.entity.Episode;
import com.movie.userservice.entity.Movie;
import com.movie.userservice.exception.AppException;
import com.movie.userservice.exception.ErrorCode;
import com.movie.userservice.repository.EpisodeRepository;
import com.movie.userservice.repository.MovieRepository;
import com.movie.userservice.service.ContentAccessService;
import com.movie.userservice.service.StreamTokenService;
import com.movie.userservice.service.UserDeviceService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/stream")
@RequiredArgsConstructor
@Slf4j
@Tag(name = "Movie Stream Proxy", description = "Secure streaming proxy APIs with cookie verification and hotlink prevention")
public class MovieProxyController {

    private final StreamTokenService streamTokenService;
    private final ContentAccessService contentAccessService;
    private final UserDeviceService userDeviceService;
    private final EpisodeRepository episodeRepository;
    private final MovieRepository movieRepository;

    @Value("${app.stream.cookie-secure:true}")
    private boolean cookieSecure;

    @Value("${app.stream.allowed-origins:http://localhost:3000,http://localhost:3001,http://localhost:8080,http://localhost:8081}")
    private List<String> allowedOrigins;

    @Value("${app.media.cloudinary.cloud-name:}")
    private String cloudName;

    private final HttpClient httpClient = HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.ALWAYS)
            .build();

    @PostMapping("/token")
    @Operation(summary = "Generate stream OTT token")
    public ResponseEntity<ApiResponse<StreamTokenResponse>> generateTokenPost(
            @RequestHeader("X-Device-Id") String deviceId,
            @RequestBody StreamTokenRequest tokenRequest) {
        userDeviceService.assertActiveDevice(deviceId);
        verifyEpisodeAccess(tokenRequest.getEpisodeId());
        return ResponseEntity.ok(ApiResponse.success(
                streamTokenService.generateToken(tokenRequest),
                "Success"));
    }

    @GetMapping("/token")
    @Operation(summary = "Generate stream OTT token")
    public ResponseEntity<ApiResponse<StreamTokenResponse>> generateTokenGet(
            @RequestHeader("X-Device-Id") String deviceId,
            @RequestParam(required = false) String episodeId) {
        userDeviceService.assertActiveDevice(deviceId);
        verifyEpisodeAccess(episodeId);
        StreamTokenRequest tokenRequest = StreamTokenRequest.builder()
                .episodeId(episodeId)
                .build();
        return ResponseEntity.ok(ApiResponse.success(
                streamTokenService.generateToken(tokenRequest),
                "Success"));
    }

    @GetMapping("/watch.m3u8")
    @Operation(summary = "Watch entry point, validates token and sets stream session cookie")
    public void watch(
            @RequestParam String token,
            HttpServletRequest request,
            HttpServletResponse response) throws IOException {
        if (!isAllowedOrigin(request)) {
            response.sendError(HttpServletResponse.SC_FORBIDDEN, "Access denied: hotlinking is blocked");
            return;
        }

        String targetM3u8Url = streamTokenService.useToken(token);
        if (targetM3u8Url == null) {
            response.sendError(HttpServletResponse.SC_FORBIDDEN, "Invalid or expired streaming token");
            return;
        }

        String sessionId = UUID.randomUUID().toString().replace("-", "");
        String remoteBaseUrl = extractBaseUrl(targetM3u8Url);
        streamTokenService.registerSession(sessionId, remoteBaseUrl);

        ResponseCookie.ResponseCookieBuilder cookieBuilder = ResponseCookie.from("streamSession", sessionId)
                .httpOnly(true)
                .path("/api/stream/")
                .maxAge(3 * 3600);

        if (cookieSecure) {
            cookieBuilder.secure(true).sameSite("None"); // Cross-origin in production requires Secure=true
        } else {
            cookieBuilder.secure(false).sameSite("Lax"); // Local development (same-site cross-origin)
        }

        ResponseCookie cookie = cookieBuilder.build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());

        log.info("Initialized protected watch session {}", sessionId);

        proxyRequest(targetM3u8Url, request, response);
    }

    @GetMapping("/{*subpath}")
    @Operation(summary = "Proxy HLS sub-playlists and ts segments")
    public void proxyStream(
            @PathVariable String subpath,
            HttpServletRequest request,
            HttpServletResponse response) throws IOException {
        if (!isAllowedOrigin(request)) {
            response.sendError(HttpServletResponse.SC_FORBIDDEN, "Access denied: hotlinking is blocked");
            return;
        }

        String sessionId = getSessionIdFromCookie(request);
        if (sessionId == null || !streamTokenService.isSessionValid(sessionId)) {
            response.sendError(HttpServletResponse.SC_FORBIDDEN, "Unauthorized stream session");
            return;
        }

        String remoteBaseUrl = streamTokenService.getRemoteBaseUrl(sessionId);
        if (remoteBaseUrl == null) {
            response.sendError(HttpServletResponse.SC_FORBIDDEN, "Expired stream session");
            return;
        }

        String cleanSubpath = subpath;
        if (cleanSubpath.startsWith("/")) {
            cleanSubpath = cleanSubpath.substring(1);
        }

        String targetUrl;
        if (cloudName != null && !cloudName.isBlank() && cleanSubpath.startsWith(cloudName + "/")) {
            targetUrl = "https://res.cloudinary.com/" + cleanSubpath;
        } else {
            targetUrl = remoteBaseUrl + cleanSubpath;
        }

        String queryString = request.getQueryString();
        if (queryString != null && !queryString.isEmpty()) {
            targetUrl += "?" + queryString;
        }

        log.debug("Proxying protected stream resource for session {}", sessionId);

        // 4. Proxy the request
        proxyRequest(targetUrl, request, response);
    }

    private String getSessionIdFromCookie(HttpServletRequest request) {
        if (request.getCookies() != null) {
            for (Cookie cookie : request.getCookies()) {
                if ("streamSession".equals(cookie.getName())) {
                    return cookie.getValue();
                }
            }
        }
        return null;
    }

    private void proxyRequest(String targetUrl, HttpServletRequest request, HttpServletResponse response) {
        if (targetUrl == null || (!targetUrl.startsWith("http://") && !targetUrl.startsWith("https://"))) {
            log.error("Invalid proxy target URL (not an HTTP/HTTPS URL)");
            try {
                response.sendError(HttpServletResponse.SC_BAD_GATEWAY,
                        "Invalid stream source URL: expected an HTTP/HTTPS URL");
            } catch (IOException ioException) {
                log.error("Failed to send error response", ioException);
            }
            return;
        }

        try {
            HttpRequest.Builder requestBuilder = HttpRequest.newBuilder()
                    .uri(URI.create(targetUrl))
                    .GET();

            String userAgent = request.getHeader("User-Agent");
            if (userAgent != null) {
                requestBuilder.header("User-Agent", userAgent);
            }

            String range = request.getHeader("Range");
            if (range != null) {
                requestBuilder.header("Range", range);
            }

            HttpRequest remoteRequest = requestBuilder.build();
            HttpResponse<InputStream> remoteResponse = httpClient.send(
                    remoteRequest,
                    HttpResponse.BodyHandlers.ofInputStream());

            response.setStatus(remoteResponse.statusCode());

            remoteResponse.headers().firstValue("Content-Type").ifPresent(response::setContentType);
            remoteResponse.headers().firstValue("Accept-Ranges")
                    .ifPresent(val -> response.setHeader("Accept-Ranges", val));
            remoteResponse.headers().firstValue("Content-Range")
                    .ifPresent(val -> response.setHeader("Content-Range", val));
            remoteResponse.headers().firstValue("Content-Disposition")
                    .ifPresent(val -> response.setHeader("Content-Disposition", val));

            boolean isM3u8 = remoteResponse.headers().firstValue("Content-Type")
                    .map(ct -> ct.toLowerCase().contains("mpegurl") || ct.toLowerCase().contains("m3u8") || targetUrl.contains(".m3u8"))
                    .orElse(false);

            if (isM3u8) {
                try (InputStream in = remoteResponse.body();
                     OutputStream out = response.getOutputStream()) {
                    if (in != null) {
                        String content = new String(in.readAllBytes(), StandardCharsets.UTF_8);
                        content = content.replaceAll("(?m)^/(?!/)", "/api/stream/");
                        byte[] outBytes = content.getBytes(StandardCharsets.UTF_8);
                        response.setContentLength(outBytes.length);
                        out.write(outBytes);
                    }
                }
            } else {
                remoteResponse.headers().firstValue("Content-Length")
                        .ifPresent(len -> response.setHeader("Content-Length", len));
                try (InputStream in = remoteResponse.body();
                     OutputStream out = response.getOutputStream()) {
                    if (in != null) {
                        in.transferTo(out);
                    }
                }
            }
        } catch (Exception e) {
            log.error("Failed to proxy protected stream request", e);
            try {
                if (!response.isCommitted()) {
                    response.sendError(HttpServletResponse.SC_BAD_GATEWAY, "Gateway streaming error: " + e.getMessage());
                }
            } catch (IOException ioException) {
                log.error("Failed to send SC_BAD_GATEWAY error", ioException);
            }
        }
    }

    private boolean isAllowedOrigin(HttpServletRequest request) {
        String referer = request.getHeader("Referer");
        String origin = request.getHeader("Origin");

        log.debug("Verifying headers - Referer: {}, Origin: {}", referer, origin);

        if (referer != null && !referer.isEmpty()) {
            if (allowedOrigins.stream().noneMatch(allowed -> isAllowedReferer(referer, allowed))) {
                log.warn("Access denied: Referer '{}' is not in allowed origins", referer);
                return false;
            }
        }

        if (origin != null && !origin.isEmpty()) {
            if (allowedOrigins.stream().noneMatch(allowed -> normalizeOrigin(origin).equals(normalizeOrigin(allowed)))) {
                log.warn("Access denied: Origin '{}' is not in allowed origins", origin);
                return false;
            }
        }

        return true;
    }

    private boolean isAllowedReferer(String referer, String allowedOrigin) {
        String normalizedAllowed = normalizeOrigin(allowedOrigin);
        return referer.equals(normalizedAllowed) || referer.startsWith(normalizedAllowed + "/");
    }

    private String normalizeOrigin(String value) {
        return value.endsWith("/") ? value.substring(0, value.length() - 1) : value;
    }

    private String extractBaseUrl(String url) {
        int lastSlash = url.lastIndexOf('/');
        if (lastSlash != -1) {
            return url.substring(0, lastSlash + 1);
        }
        return url;
    }

    /**
     * Verify that the current user has access to stream the given episode.
     * Throws SUBSCRIPTION_REQUIRED if the episode is locked behind a subscription.
     */
    private void verifyEpisodeAccess(String episodeId) {
        if (episodeId == null || episodeId.isBlank()) {
            throw new AppException(ErrorCode.RESOURCE_NOT_FOUND);
        }

        try {
            UUID epId = UUID.fromString(episodeId);
            Episode episode = episodeRepository.findById(epId)
                    .filter(Episode::isActive)
                    .orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND));

            Movie movie = movieRepository.findById(episode.getMovieId())
                    .orElseThrow(() -> new AppException(ErrorCode.MOVIE_NOT_FOUND));

            // Determine episode index based on sort order
            List<Episode> allEpisodes = episodeRepository.findByMovieIdAndIsActiveTrueOrderBySortOrderAsc(movie.getId());
            int episodeIndex = 0;
            java.util.Map<String, Integer> logicalIndexes = new java.util.LinkedHashMap<>();
            for (Episode candidate : allEpisodes) {
                String key = episodeLogicalKey(candidate);
                logicalIndexes.putIfAbsent(key, logicalIndexes.size());
                if (candidate.getId().equals(epId)) {
                    episodeIndex = logicalIndexes.get(key);
                    break;
                }
            }

            UUID userId = getCurrentUserId();
            if (!contentAccessService.canAccessEpisode(userId, movie, episodeIndex)) {
                throw new AppException(ErrorCode.SUBSCRIPTION_REQUIRED);
            }

        } catch (AppException ae) {
            throw ae;
        } catch (IllegalArgumentException e) {
            throw new AppException(ErrorCode.RESOURCE_NOT_FOUND);
        } catch (RuntimeException e) {
            log.error("Failed to verify episode access for episodeId={}", episodeId, e);
            throw new AppException(ErrorCode.UNAUTHORIZED_ACCESS);
        }
    }

    private String episodeLogicalKey(Episode episode) {
        String value = episode.getEpisodeSlug();
        if (value == null || value.isBlank()) {
            value = episode.getSourceEpisodeName();
        }
        return value == null || value.isBlank()
                ? episode.getId().toString()
                : value.trim().toLowerCase(java.util.Locale.ROOT);
    }

    private UUID getCurrentUserId() {
        try {
            Authentication auth = SecurityContextHolder.getContext().getAuthentication();
            if (auth != null && auth.getPrincipal() instanceof Jwt jwt) {
                String sub = jwt.getSubject();
                return sub != null ? UUID.fromString(sub) : null;
            }
        } catch (Exception e) {
            log.debug("Could not extract user ID from security context", e);
        }
        return null;
    }
}
