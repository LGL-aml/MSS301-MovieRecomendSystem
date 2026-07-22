package com.movie.userservice.search.meili;

import com.movie.userservice.entity.Movie;
import com.movie.userservice.entity.MovieCategory;
import com.movie.userservice.entity.MovieCountry;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.LinkedHashSet;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class MovieSearchDocumentTest {
    @Test
    void mapsTaxonomyPeopleAndDisplayOverrides() {
        Movie movie = Movie.builder()
                .id(UUID.randomUUID())
                .slug("spirited-away")
                .name("Vùng Đất Linh Hồn")
                .localTitle("Sen và Chihiro")
                .originName("Spirited Away")
                .actor("Rumi Hiiragi, Miyu Irino")
                .director("Hayao Miyazaki")
                .releaseYear(2001)
                .popularityScore(99)
                .releaseRank(10)
                .updatedAt(LocalDateTime.of(2026, 7, 21, 12, 0))
                .categories(new LinkedHashSet<>())
                .countries(new LinkedHashSet<>())
                .build();
        movie.getCategories().add(MovieCategory.builder().slug("hoat-hinh").name("Hoạt Hình").build());
        movie.getCountries().add(MovieCountry.builder().slug("nhat-ban").name("Nhật Bản").build());

        MovieSearchDocument document = MovieSearchDocument.from(movie);

        assertThat(document.title()).isEqualTo("Sen và Chihiro");
        assertThat(document.originalTitle()).isEqualTo("Spirited Away");
        assertThat(document.actors()).containsExactly("Rumi Hiiragi", "Miyu Irino");
        assertThat(document.categorySlugs()).containsExactly("hoat-hinh");
        assertThat(document.countrySlugs()).containsExactly("nhat-ban");
    }
}
