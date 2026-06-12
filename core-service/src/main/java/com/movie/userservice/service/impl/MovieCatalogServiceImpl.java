package com.movie.userservice.service.impl;

import com.movie.userservice.dto.response.CatalogCategoryResponse;
import com.movie.userservice.dto.response.CatalogMovieListResponse;
import com.movie.userservice.dto.response.CatalogMoviePageResponse;
import com.movie.userservice.dto.response.CatalogMovieResponse;
import com.movie.userservice.dto.response.CatalogMovieTaxonomyResponse;
import com.movie.userservice.dto.response.CatalogMovieTmdbResponse;
import com.movie.userservice.dto.response.CatalogPaginationResponse;
import com.movie.userservice.entity.Movie;
import com.movie.userservice.entity.MovieCategory;
import com.movie.userservice.entity.MovieCountry;
import com.movie.userservice.exception.AppException;
import com.movie.userservice.exception.ErrorCode;
import com.movie.userservice.repository.MovieCategoryRepository;
import com.movie.userservice.repository.MovieCountryRepository;
import com.movie.userservice.repository.MovieRepository;
import com.movie.userservice.service.MovieCatalogService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

import java.text.Normalizer;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class MovieCatalogServiceImpl implements MovieCatalogService {

    private final MovieRepository movieRepository;
    private final MovieCategoryRepository movieCategoryRepository;
    private final MovieCountryRepository movieCountryRepository;

    @Override
    public CatalogMoviePageResponse getAllMovies(int page, int limit) {
        Page<Movie> movies = movieRepository.findAllByOrderByReleaseRankDesc(pageRequest(page, limit));
        return new CatalogMoviePageResponse(
                "Tat ca phim",
                movies.getContent().stream().map(this::toMovieResponse).toList(),
                toPagination(movies)
        );
    }

    @Override
    public CatalogMoviePageResponse getLatestMovies(int page, int limit) {
        Page<Movie> movies = movieRepository.findAllByOrderByReleaseRankDesc(pageRequest(page, limit));
        return new CatalogMoviePageResponse(
                "Phim moi cap nhat",
                movies.getContent().stream().map(this::toMovieResponse).toList(),
                toPagination(movies)
        );
    }

    @Override
    public CatalogMovieListResponse getTrendingMovies(int limit) {
        Page<Movie> movies = movieRepository.findAllByOrderByPopularityScoreDescReleaseRankDesc(pageRequest(1, limit));
        return new CatalogMovieListResponse(
                "Phim noi bat",
                movies.getContent().stream().map(this::toMovieResponse).toList()
        );
    }

    @Override
    public CatalogMovieListResponse getMoviesByCountry(String countrySlug, int limit) {
        MovieCountry country = movieCountryRepository.findBySlug(countrySlug)
                .orElseThrow(() -> new AppException(ErrorCode.CATALOG_NOT_FOUND));
        Page<Movie> movies = movieRepository.findByCountriesSlugOrderByPopularityScoreDescReleaseRankDesc(
                countrySlug,
                pageRequest(1, limit)
        );
        return new CatalogMovieListResponse(
                "Phim " + country.getName() + " moi",
                movies.getContent().stream().map(this::toMovieResponse).toList()
        );
    }

    @Override
    public CatalogMoviePageResponse getMoviesByCategory(String categorySlug, int page, int limit) {
        MovieCategory category = movieCategoryRepository.findBySlug(categorySlug)
                .orElseThrow(() -> new AppException(ErrorCode.CATALOG_NOT_FOUND));
        Page<Movie> movies = movieRepository.findByCategoriesSlugOrderByPopularityScoreDescReleaseRankDesc(
                categorySlug,
                pageRequest(page, limit)
        );
        return new CatalogMoviePageResponse(
                "The loai " + category.getName(),
                movies.getContent().stream().map(this::toMovieResponse).toList(),
                toPagination(movies)
        );
    }

    @Override
    public CatalogMoviePageResponse searchMovies(String keyword, int page, int limit) {
        String normalizedKeyword = keyword == null ? "" : keyword.trim();
        Page<Movie> movies;

        if (matchesMovieType(normalizedKeyword, "movie")) {
            movies = movieRepository.findByTmdbTypeOrderByPopularityScoreDescReleaseRankDesc(
                    "movie",
                    pageRequest(page, limit)
            );
        } else if (matchesMovieType(normalizedKeyword, "series")) {
            movies = movieRepository.findByTmdbTypeOrderByPopularityScoreDescReleaseRankDesc(
                    "series",
                    pageRequest(page, limit)
            );
        } else {
            movies = movieRepository.searchCatalog(normalizedKeyword, pageRequest(page, limit));
        }

        return new CatalogMoviePageResponse(
                normalizedKeyword.isBlank() ? "Tat ca phim" : "Ket qua cho: " + normalizedKeyword,
                movies.getContent().stream().map(this::toMovieResponse).toList(),
                toPagination(movies)
        );
    }

    @Override
    public CatalogMovieResponse getMovieDetail(String slug) {
        Movie movie = movieRepository.findBySlug(slug)
                .orElseThrow(() -> new AppException(ErrorCode.CATALOG_NOT_FOUND));
        return toMovieResponse(movie);
    }

    @Override
    public CatalogMovieListResponse getRelatedMovies(String slug, int limit) {
        Movie sourceMovie = movieRepository.findBySlug(slug)
                .orElseThrow(() -> new AppException(ErrorCode.CATALOG_NOT_FOUND));

        Set<String> categorySlugs = sourceMovie.getCategories().stream()
                .map(MovieCategory::getSlug)
                .collect(LinkedHashSet::new, Set::add, Set::addAll);

        Set<Movie> relatedMovies = new LinkedHashSet<>();

        if (!categorySlugs.isEmpty()) {
            Page<Movie> relatedByCategory =
                    movieRepository.findDistinctByCategoriesSlugInAndSlugNotOrderByPopularityScoreDescReleaseRankDesc(
                            categorySlugs,
                            slug,
                            pageRequest(1, limit)
                    );
            relatedMovies.addAll(relatedByCategory.getContent());
        }

        if (relatedMovies.size() < limit && !sourceMovie.getCountries().isEmpty()) {
            String countrySlug = sourceMovie.getCountries().iterator().next().getSlug();
            Page<Movie> sameCountry = movieRepository.findByCountriesSlugOrderByPopularityScoreDescReleaseRankDesc(
                    countrySlug,
                    pageRequest(1, limit + 1)
            );
            sameCountry.getContent().stream()
                    .filter(movie -> !movie.getSlug().equals(slug))
                    .forEach(relatedMovies::add);
        }

        if (relatedMovies.size() < limit) {
            Page<Movie> trending = movieRepository.findAllByOrderByPopularityScoreDescReleaseRankDesc(pageRequest(1, limit + 1));
            trending.getContent().stream()
                    .filter(movie -> !movie.getSlug().equals(slug))
                    .forEach(relatedMovies::add);
        }

        List<CatalogMovieResponse> items = relatedMovies.stream()
                .limit(Math.max(1, limit))
                .map(this::toMovieResponse)
                .toList();

        return new CatalogMovieListResponse("Phim lien quan", items);
    }

    @Override
    public List<CatalogCategoryResponse> getCategories() {
        return movieCategoryRepository.findAllByOrderByNameAsc().stream()
                .map(category -> new CatalogCategoryResponse(
                        category.getId().toString(),
                        category.getName(),
                        category.getSlug(),
                        movieRepository.countByCategorySlug(category.getSlug())
                ))
                .sorted(Comparator.comparingLong(CatalogCategoryResponse::movieCount).reversed())
                .toList();
    }

    private PageRequest pageRequest(int page, int limit) {
        int normalizedPage = Math.max(1, page) - 1;
        int normalizedLimit = Math.min(Math.max(limit, 1), 48);
        return PageRequest.of(normalizedPage, normalizedLimit);
    }

    private CatalogPaginationResponse toPagination(Page<Movie> page) {
        return new CatalogPaginationResponse(
                page.getTotalElements(),
                page.getSize(),
                page.getNumber() + 1,
                page.getTotalPages()
        );
    }

    private CatalogMovieResponse toMovieResponse(Movie movie) {
        List<CatalogMovieTaxonomyResponse> categories = movie.getCategories().stream()
                .map(this::toTaxonomyResponse)
                .toList();
        List<CatalogMovieTaxonomyResponse> countries = movie.getCountries().stream()
                .map(this::toTaxonomyResponse)
                .toList();

        return new CatalogMovieResponse(
                movie.getSlug(),
                movie.getName(),
                movie.getOriginName(),
                movie.getContent(),
                movie.getPosterUrl(),
                movie.getThumbUrl(),
                movie.getTrailerUrl(),
                movie.getReleaseYear(),
                movie.getEpisodeCurrent(),
                movie.getEpisodeTotal(),
                movie.getQuality(),
                movie.getLang(),
                movie.getTime(),
                categories,
                countries,
                new CatalogMovieTmdbResponse(
                        movie.getTmdbType(),
                        movie.getTmdbVoteAverage(),
                        movie.getTmdbVoteCount(),
                        movie.getTmdbVoteAverage(),
                        movie.getTmdbVoteCount()
                )
        );
    }

    private CatalogMovieTaxonomyResponse toTaxonomyResponse(MovieCategory category) {
        return new CatalogMovieTaxonomyResponse(
                category.getId().toString(),
                category.getName(),
                category.getSlug()
        );
    }

    private CatalogMovieTaxonomyResponse toTaxonomyResponse(MovieCountry country) {
        return new CatalogMovieTaxonomyResponse(
                country.getId().toString(),
                country.getName(),
                country.getSlug()
        );
    }

    private boolean matchesMovieType(String keyword, String type) {
        String normalized = normalizeSearchKeyword(keyword);
        if (normalized.isBlank()) {
            return false;
        }

        return switch (type) {
            case "movie" -> Set.of("movie", "movies", "phimle", "phiml", "phimsingle", "single").contains(normalized);
            case "series" -> Set.of("series", "tvseries", "tvshow", "phimbo", "phimb", "show").contains(normalized);
            default -> false;
        };
    }

    private String normalizeSearchKeyword(String keyword) {
        return Normalizer.normalize(keyword == null ? "" : keyword, Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "")
                .replace("đ", "d")
                .replace("Đ", "D")
                .toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "")
                .trim();
    }
}
