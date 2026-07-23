package com.movie.userservice.controller;

import com.movie.userservice.dto.request.SearchHistoryRequest;
import com.movie.userservice.dto.response.ApiResponse;
import com.movie.userservice.dto.response.SearchHistoryResponse;
import com.movie.userservice.service.SearchHistoryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/interactions/search-history")
@RequiredArgsConstructor
@Tag(name = "Search History", description = "Per-user search history")
public class SearchHistoryController {

    private final SearchHistoryService searchHistoryService;

    @GetMapping
    @Operation(summary = "Get recent searches for the current user")
    public ResponseEntity<ApiResponse<List<SearchHistoryResponse>>> recent(
            @RequestParam(defaultValue = "10") int limit) {
        return ResponseEntity.ok(ApiResponse.success(searchHistoryService.recent(limit), "Success"));
    }

    @PostMapping
    @Operation(summary = "Record a search performed by the current user")
    public ResponseEntity<ApiResponse<Void>> log(@Valid @RequestBody SearchHistoryRequest request) {
        searchHistoryService.log(request.query(), request.resultCount());
        return ResponseEntity.accepted().body(ApiResponse.success(null, "Recorded"));
    }

    @DeleteMapping
    @Operation(summary = "Clear the current user's search history")
    public ResponseEntity<ApiResponse<Void>> clear() {
        searchHistoryService.clear();
        return ResponseEntity.ok(ApiResponse.success(null, "Cleared"));
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Delete one search-history item owned by the current user")
    public ResponseEntity<ApiResponse<Void>> delete(@PathVariable UUID id) {
        searchHistoryService.delete(id);
        return ResponseEntity.ok(ApiResponse.success(null, "Deleted"));
    }
}
