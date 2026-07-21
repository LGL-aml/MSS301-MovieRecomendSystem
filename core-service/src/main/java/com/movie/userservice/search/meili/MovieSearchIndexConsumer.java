package com.movie.userservice.search.meili;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.movie.userservice.repository.MovieRepository;
import io.micrometer.core.instrument.MeterRegistry;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@ConditionalOnProperty(name = "app.search.meilisearch.enabled", havingValue = "true", matchIfMissing = true)
@RequiredArgsConstructor
@Slf4j
public class MovieSearchIndexConsumer {
    private final ObjectMapper objectMapper;
    private final MovieRepository movieRepository;
    private final MeilisearchClient client;
    private final MeilisearchIndexManager indexManager;
    private final MeterRegistry meterRegistry;

    @KafkaListener(topics = "movie.search.index", groupId = "movie-search-indexer-v1")
    @Transactional(readOnly = true)
    public void consume(String payload) {
        try {
            MovieSearchIndexEvent event = objectMapper.readValue(payload, MovieSearchIndexEvent.class);
            if ("DELETE".equals(event.operation())) {
                client.delete(event.movieId().toString());
            } else {
                movieRepository.findSearchDocumentById(event.movieId())
                        .map(MovieSearchDocument::from)
                        .ifPresentOrElse(
                                document -> client.upsert(java.util.List.of(document)),
                                () -> client.delete(event.movieId().toString()));
            }
            meterRegistry.counter("lauphim_search_index_events_total", "outcome", "success").increment();
        } catch (Exception exception) {
            meterRegistry.counter("lauphim_search_index_events_total", "outcome", "error").increment();
            indexManager.markUnavailable(exception);
            throw new IllegalStateException("Could not apply movie search index event", exception);
        }
    }
}
