package com.movie.userservice.client;

import com.movie.userservice.client.dto.KkPhimCategoryResponse;
import com.movie.userservice.client.dto.KkPhimDetailResponse;
import com.movie.userservice.client.dto.KkPhimLatestResponse;
import com.movie.userservice.entity.ApiSource;
import com.movie.userservice.enums.EndpointVersion;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.web.client.RestTemplateBuilder;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponentsBuilder;

import java.time.Duration;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.UUID;
import java.util.function.Supplier;

@Component
@Slf4j
@RequiredArgsConstructor
public class KkPhimApiClient {

    private final RestTemplateBuilder restTemplateBuilder;
    private final ConcurrentHashMap<UUID, AtomicLong> nextRequestNanos = new ConcurrentHashMap<>();

    private RestTemplate getRestTemplate(ApiSource source) {
        return restTemplateBuilder
                .setConnectTimeout(Duration.ofMillis(source.getRequestTimeoutMs()))
                .setReadTimeout(Duration.ofMillis(source.getRequestTimeoutMs()))
                .build();
    }

    public KkPhimLatestResponse getLatestMovies(ApiSource source, int page) {
        RestTemplate restTemplate = getRestTemplate(source);
        
        String endpoint = "/danh-sach/phim-moi-cap-nhat";
        if (source.getEndpointVersion() == EndpointVersion.V2) {
            endpoint = "/danh-sach/phim-moi-cap-nhat-v2";
        } else if (source.getEndpointVersion() == EndpointVersion.V3) {
            endpoint = "/danh-sach/phim-moi-cap-nhat-v3";
        }
        
        String url = UriComponentsBuilder.fromHttpUrl(source.getBaseUrl())
                .path(endpoint)
                .queryParam("page", page)
                .toUriString();
                
        log.debug("Calling latest movies API: {}", url);
        ResponseEntity<KkPhimLatestResponse> response = executeWithRetry(source,
                "latest movies page " + page,
                () -> restTemplate.getForEntity(url, KkPhimLatestResponse.class));
        return response.getBody();
    }

    public KkPhimDetailResponse getMovieDetail(ApiSource source, String slug) {
        RestTemplate restTemplate = getRestTemplate(source);
        String url = UriComponentsBuilder.fromHttpUrl(source.getBaseUrl())
                .path("/phim/{slug}")
                .buildAndExpand(slug)
                .toUriString();
                
        log.debug("Calling movie detail API: {}", url);
        ResponseEntity<KkPhimDetailResponse> response = executeWithRetry(source,
                "movie detail " + slug,
                () -> restTemplate.getForEntity(url, KkPhimDetailResponse.class));
        return response.getBody();
    }

    public KkPhimCategoryResponse getCategories(ApiSource source) {
        RestTemplate restTemplate = getRestTemplate(source);
        String url = UriComponentsBuilder.fromHttpUrl(source.getBaseUrl())
                .path("/the-loai")
                .toUriString();
        ResponseEntity<KkPhimCategoryResponse> response = executeWithRetry(source,
                "movie categories",
                () -> restTemplate.getForEntity(url, KkPhimCategoryResponse.class));
        return response.getBody();
    }

    public KkPhimCategoryResponse getCountries(ApiSource source) {
        RestTemplate restTemplate = getRestTemplate(source);
        String url = UriComponentsBuilder.fromHttpUrl(source.getBaseUrl())
                .path("/quoc-gia")
                .toUriString();
        ResponseEntity<KkPhimCategoryResponse> response = executeWithRetry(source,
                "movie countries",
                () -> restTemplate.getForEntity(url, KkPhimCategoryResponse.class));
        return response.getBody();
    }

    private <T> T executeWithRetry(ApiSource source, String operation, Supplier<T> request) {
        RestClientException lastFailure = null;
        int maxAttempts = Math.max(1, (source.getMaxRetries() == null ? 3 : source.getMaxRetries()) + 1);
        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            try {
                acquireRateLimit(source);
                return request.get();
            } catch (RestClientException failure) {
                lastFailure = failure;
                if (!isTransient(failure) || attempt == maxAttempts) {
                    throw failure;
                }

                long configuredDelay = Math.max(100L,
                        source.getRetryDelayMs() == null ? 2_000L : source.getRetryDelayMs());
                long exponentialBackoff = Math.min(60_000L, configuredDelay * (1L << Math.min(attempt - 1, 10)));
                long delayMs = retryAfterMillis(failure, exponentialBackoff)
                        + ThreadLocalRandom.current().nextLong(Math.max(1L, configuredDelay / 4));
                log.warn("Transient KKPhim failure for {} (attempt {}/{}); retrying in {} ms: {}",
                        operation, attempt, maxAttempts, delayMs, failure.getMessage());
                try {
                    Thread.sleep(delayMs);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw failure;
                }
            }
        }
        throw lastFailure;
    }

    private void acquireRateLimit(ApiSource source) {
        int permitsPerSecond = Math.max(1,
                source.getRateLimitPerSecond() == null ? 5 : source.getRateLimitPerSecond());
        long intervalNanos = TimeUnit.SECONDS.toNanos(1) / permitsPerSecond;
        AtomicLong next = nextRequestNanos.computeIfAbsent(source.getId(), ignored -> new AtomicLong());
        while (true) {
            long now = System.nanoTime();
            long current = next.get();
            long slot = Math.max(now, current);
            if (next.compareAndSet(current, slot + intervalNanos)) {
                long waitNanos = slot - now;
                if (waitNanos > 0) {
                    try {
                        TimeUnit.NANOSECONDS.sleep(waitNanos);
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                        throw new RestClientException("Interrupted while waiting for provider rate limit", interrupted);
                    }
                }
                return;
            }
        }
    }

    private long retryAfterMillis(RestClientException failure, long fallback) {
        if (failure instanceof HttpClientErrorException clientFailure
                && clientFailure.getStatusCode().value() == 429
                && clientFailure.getResponseHeaders() != null) {
            String retryAfter = clientFailure.getResponseHeaders().getFirst("Retry-After");
            if (retryAfter != null) {
                try {
                    return Math.min(300_000L, Long.parseLong(retryAfter.trim()) * 1000L);
                } catch (NumberFormatException ignored) {
                    // HTTP-date Retry-After is provider-specific; use exponential fallback.
                }
            }
        }
        return fallback;
    }

    private boolean isTransient(RestClientException failure) {
        return failure instanceof ResourceAccessException
                || failure instanceof HttpServerErrorException
                || failure instanceof HttpClientErrorException clientFailure
                && clientFailure.getStatusCode().value() == 429;
    }
}
