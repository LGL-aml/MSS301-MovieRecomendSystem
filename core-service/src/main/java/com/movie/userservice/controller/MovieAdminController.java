package com.movie.userservice.controller;

import com.movie.userservice.dto.request.UpsertMovieRequest;
import com.movie.userservice.dto.response.AdminMovieResponse;
import com.movie.userservice.dto.response.ApiResponse;
import com.movie.userservice.dto.response.MovieAdminTaxonomiesResponse;
import com.movie.userservice.service.MovieAdminService;
import com.movie.userservice.util.JwtUserContext;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/movies/admin")
@RequiredArgsConstructor
@Tag(name = "Movie Admin", description = "Movie management APIs for admin dashboard")
public class MovieAdminController {

    private final MovieAdminService movieAdminService;

    @GetMapping
    @Operation(summary = "Get movies for admin dashboard")
    public ResponseEntity<ApiResponse<Page<AdminMovieResponse>>> getMovies(
            @RequestParam(defaultValue = "") String keyword,
            Pageable pageable
    ) {
        JwtUserContext.verifyAdminRole();
        return ResponseEntity.ok(ApiResponse.success(
                movieAdminService.getMoviesForAdmin(keyword, pageable),
                "Success"
        ));
    }

    @GetMapping("/taxonomies")
    @Operation(summary = "Get movie categories and countries for admin form")
    public ResponseEntity<ApiResponse<MovieAdminTaxonomiesResponse>> getTaxonomies() {
        JwtUserContext.verifyAdminRole();
        return ResponseEntity.ok(ApiResponse.success(
                movieAdminService.getTaxonomies(),
                "Success"
        ));
    }

    @GetMapping("/{slug}")
    @Operation(summary = "Get movie detail for admin")
    public ResponseEntity<ApiResponse<AdminMovieResponse>> getMovie(@PathVariable String slug) {
        JwtUserContext.verifyAdminRole();
        return ResponseEntity.ok(ApiResponse.success(
                movieAdminService.getMovieForAdmin(slug),
                "Success"
        ));
    }

    @PostMapping
    @Operation(summary = "Create movie")
    public ResponseEntity<ApiResponse<AdminMovieResponse>> createMovie(
            @Valid @RequestBody UpsertMovieRequest request
    ) {
        JwtUserContext.verifyAdminRole();
        return ResponseEntity.ok(ApiResponse.success(
                movieAdminService.createMovie(request),
                "Movie created successfully"
        ));
    }

    @PutMapping("/{slug}")
    @Operation(summary = "Update movie")
    public ResponseEntity<ApiResponse<AdminMovieResponse>> updateMovie(
            @PathVariable String slug,
            @Valid @RequestBody UpsertMovieRequest request
    ) {
        JwtUserContext.verifyAdminRole();
        return ResponseEntity.ok(ApiResponse.success(
                movieAdminService.updateMovie(slug, request),
                "Movie updated successfully"
        ));
    }

    @DeleteMapping("/{slug}")
    @Operation(summary = "Delete movie")
    public ResponseEntity<ApiResponse<Void>> deleteMovie(@PathVariable String slug) {
        JwtUserContext.verifyAdminRole();
        movieAdminService.deleteMovie(slug);
        return ResponseEntity.ok(ApiResponse.success(null, "Movie deleted successfully"));
    }
}
