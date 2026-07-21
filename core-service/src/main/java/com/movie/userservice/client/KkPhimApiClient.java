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
import java.util.function.Supplier;

@Component
@Slf4j
@RequiredArgsConstructor
public class KkPhimApiClient {

    private static final int MAX_ATTEMPTS = 3;
    private static final long INITIAL_BACKOFF_MS = 500L;

    private final RestTemplateBuilder restTemplateBuilder;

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
        ResponseEntity<KkPhimLatestResponse> response = executeWithRetry(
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
        ResponseEntity<KkPhimDetailResponse> response = executeWithRetry(
                "movie detail " + slug,
                () -> restTemplate.getForEntity(url, KkPhimDetailResponse.class));
        return response.getBody();
    }

    public KkPhimCategoryResponse getCategories(ApiSource source) {
        RestTemplate restTemplate = getRestTemplate(source);
        String url = UriComponentsBuilder.fromHttpUrl(source.getBaseUrl())
                .path("/the-loai")
                .toUriString();
        ResponseEntity<KkPhimCategoryResponse> response = executeWithRetry(
                "movie categories",
                () -> restTemplate.getForEntity(url, KkPhimCategoryResponse.class));
        return response.getBody();
    }

    public KkPhimCategoryResponse getCountries(ApiSource source) {
        RestTemplate restTemplate = getRestTemplate(source);
        String url = UriComponentsBuilder.fromHttpUrl(source.getBaseUrl())
                .path("/quoc-gia")
                .toUriString();
        ResponseEntity<KkPhimCategoryResponse> response = executeWithRetry(
                "movie countries",
                () -> restTemplate.getForEntity(url, KkPhimCategoryResponse.class));
        return response.getBody();
    }

    private <T> T executeWithRetry(String operation, Supplier<T> request) {
        RestClientException lastFailure = null;
        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            try {
                return request.get();
            } catch (RestClientException failure) {
                lastFailure = failure;
                if (!isTransient(failure) || attempt == MAX_ATTEMPTS) {
                    throw failure;
                }

                long exponentialBackoff = INITIAL_BACKOFF_MS << (attempt - 1);
                long jitter = ThreadLocalRandom.current().nextLong(250L);
                long delayMs = exponentialBackoff + jitter;
                log.warn("Transient KKPhim failure for {} (attempt {}/{}); retrying in {} ms: {}",
                        operation, attempt, MAX_ATTEMPTS, delayMs, failure.getMessage());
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

    private boolean isTransient(RestClientException failure) {
        return failure instanceof ResourceAccessException
                || failure instanceof HttpServerErrorException
                || failure instanceof HttpClientErrorException clientFailure
                && clientFailure.getStatusCode().value() == 429;
    }
}
