package com.movie.userservice.search.meili;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.movie.userservice.search.MovieSearchRepository.MovieSearchPage;
import com.movie.userservice.search.MovieSearchRepository.MovieSearchQuery;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class MeilisearchSearchRepositoryTest {
    @Test
    void sendsSafeFiltersThresholdAndPreservesRankedIds() throws Exception {
        MeilisearchClient client = mock(MeilisearchClient.class);
        MeilisearchIndexManager indexManager = mock(MeilisearchIndexManager.class);
        when(indexManager.isReady()).thenReturn(true);
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        when(client.search(org.mockito.ArgumentMatchers.anyMap())).thenReturn(new ObjectMapper().readTree("""
                {"hits":[
                  {"id":"%s","_rankingScore":0.98},
                  {"id":"%s","_rankingScore":0.81}
                ],"estimatedTotalHits":2}
                """.formatted(first, second)));
        MeilisearchSearchRepository repository = new MeilisearchSearchRepository(
                client, indexManager, new SimpleMeterRegistry());
        ReflectionTestUtils.setField(repository, "rankingScoreThreshold", 0.20d);
        ReflectionTestUtils.setField(repository, "semanticEnabled", true);
        ReflectionTestUtils.setField(repository, "semanticRatio", 0.25d);
        ReflectionTestUtils.setField(repository, "semanticEmbedder", "movie-content");

        MovieSearchPage page = repository.search(new MovieSearchQuery(
                "phim hay", List.of("hanh-dong", "anime"), "nhat-ban", 2026,
                "vietsub", "movie", 12, 0, "year", "desc", false, true));

        ArgumentCaptor<Map<String, Object>> request = ArgumentCaptor.forClass(Map.class);
        verify(client).search(request.capture());
        assertThat(request.getValue().get("rankingScoreThreshold")).isEqualTo(0.20d);
        assertThat(request.getValue().get("filter").toString())
                .contains("is_publicly_available = true", "category_slugs IN", "country_slugs", "year = 2026");
        assertThat(request.getValue().get("sort")).isEqualTo(List.of("year:desc"));
        assertThat(request.getValue().get("hybrid")).isEqualTo(Map.of(
                "semanticRatio", 0.25d,
                "embedder", "movie-content"));
        assertThat(page.hits()).extracting(hit -> hit.movieId()).containsExactly(first, second);
    }
}
