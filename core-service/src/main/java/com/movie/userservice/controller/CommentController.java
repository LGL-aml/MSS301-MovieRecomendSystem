package com.movie.userservice.controller;

import com.movie.userservice.dto.request.CommentReportRequest;
import com.movie.userservice.dto.request.CommentRequest;
import com.movie.userservice.dto.response.ApiResponse;
import com.movie.userservice.dto.response.CommentResponse;
import com.movie.userservice.service.CommentService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/interactions/movies/{movieSlug}/comments")
@RequiredArgsConstructor
public class CommentController {

    private final CommentService commentService;

    @GetMapping
    public ResponseEntity<ApiResponse<Page<CommentResponse>>> list(
            @PathVariable String movieSlug,
            @PageableDefault(size = 20) Pageable pageable) {
        return ResponseEntity.ok(ApiResponse.success(commentService.list(movieSlug, pageable), "Success"));
    }

    @PostMapping
    public ResponseEntity<ApiResponse<CommentResponse>> create(
            @PathVariable String movieSlug,
            @Valid @RequestBody CommentRequest request) {
        return ResponseEntity.ok(ApiResponse.success(
                commentService.create(movieSlug, request.content()), "Comment posted"));
    }

    @DeleteMapping("/{commentId}")
    public ResponseEntity<ApiResponse<Void>> delete(
            @PathVariable String movieSlug,
            @PathVariable UUID commentId) {
        commentService.delete(movieSlug, commentId);
        return ResponseEntity.ok(ApiResponse.success(null, "Comment deleted"));
    }

    @PostMapping("/{commentId}/vote")
    public ResponseEntity<ApiResponse<Void>> vote(
            @PathVariable String movieSlug,
            @PathVariable UUID commentId,
            @org.springframework.web.bind.annotation.RequestParam boolean isUpvote) {
        commentService.vote(movieSlug, commentId, isUpvote);
        return ResponseEntity.ok(ApiResponse.success(null, "Vote recorded"));
    }

    @PostMapping("/{commentId}/replies")
    public ResponseEntity<ApiResponse<CommentResponse>> reply(
            @PathVariable String movieSlug,
            @PathVariable UUID commentId,
            @Valid @RequestBody CommentRequest request) {
        return ResponseEntity.ok(ApiResponse.success(
                commentService.reply(movieSlug, commentId, request.content()), "Reply posted"));
    }

    @PostMapping("/{commentId}/report")
    public ResponseEntity<ApiResponse<Void>> report(
            @PathVariable String movieSlug,
            @PathVariable UUID commentId,
            @RequestBody(required = false) CommentReportRequest request) {
        commentService.report(movieSlug, commentId, request == null ? null : request.reason());
        return ResponseEntity.ok(ApiResponse.success(null, "Report submitted"));
    }
}
