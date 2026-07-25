package com.movie.userservice.search;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.namedparam.SqlParameterSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class MovieSearchRepositoryTest {

    @Mock
    private NamedParameterJdbcTemplate jdbcTemplate;
    @Mock
    private MovieSearchIndexManager indexManager;

    private MovieSearchRepository repository;

    @BeforeEach
    void setUp() {
        repository = new MovieSearchRepository(
                jdbcTemplate,
                indexManager,
                new SimpleMeterRegistry());
    }

    @Test
    @SuppressWarnings("unchecked")
    void searchBindsUserInputAndWhitelistsSort() {
        when(indexManager.isReady()).thenReturn(true);
        when(jdbcTemplate.query(anyString(), any(SqlParameterSource.class), any(RowMapper.class)))
                .thenReturn(List.of());
        String maliciousKeyword = "movie' OR 1=1 --";
        String maliciousCategory = "action') DROP TABLE movies; --";

        repository.search(new MovieSearchRepository.MovieSearchQuery(
                maliciousKeyword,
                List.of(maliciousCategory),
                null,
                null,
                null,
                null,
                10,
                0,
                "release_year; DROP TABLE movies",
                "desc; DROP TABLE movies",
                false,
                false));

        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<SqlParameterSource> parameters =
                ArgumentCaptor.forClass(SqlParameterSource.class);
        verify(jdbcTemplate).query(sql.capture(), parameters.capture(), any(RowMapper.class));

        assertFalse(sql.getValue().contains(maliciousKeyword));
        assertFalse(sql.getValue().contains(maliciousCategory));
        assertTrue(sql.getValue().contains("ORDER BY relevance DESC"));
        assertTrue(sql.getValue().contains("lifecycle_status = 'PUBLISHED'"));
        assertTrue(sql.getValue().contains("availability_end_at > CURRENT_TIMESTAMP"));
        assertEquals(maliciousKeyword, parameters.getValue().getValue("keyword"));
        assertEquals(List.of(maliciousCategory), parameters.getValue().getValue("categories"));
    }
}
