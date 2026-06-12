package com.movie.userservice.controller;

import com.movie.userservice.dto.response.ApiResponse;
import com.movie.userservice.dto.response.CatalogCategoryResponse;
import com.movie.userservice.service.MovieCatalogService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/categories")
@RequiredArgsConstructor
@Tag(name = "Movie Categories", description = "Category APIs for frontend navigation")
public class CategoryController {

    private final MovieCatalogService movieCatalogService;

    @GetMapping
    @Operation(summary = "Get all categories")
    public ResponseEntity<ApiResponse<List<CatalogCategoryResponse>>> getCategories() {
        return ResponseEntity.ok(ApiResponse.success(
                movieCatalogService.getCategories(),
                "Success"
        ));
    }
}
