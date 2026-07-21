package com.movie.userservice.controller;

import com.movie.userservice.dto.response.ApiResponse;
import com.movie.userservice.dto.response.CommentReportResponse;
import com.movie.userservice.service.CommentService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/admin/comments")
@RequiredArgsConstructor
@Tag(name = "Comment Moderation", description = "Admin comment moderation APIs")
public class AdminCommentController {

    private final CommentService commentService;

    @GetMapping("/reports")
    @Operation(summary = "List pending comment reports")
    public ResponseEntity<ApiResponse<List<CommentReportResponse>>> reports() {
        return ResponseEntity.ok(ApiResponse.success(commentService.listReports(), "Success"));
    }

    @PutMapping("/{commentId}/hide")
    @Operation(summary = "Hide a comment (moderation)")
    public ResponseEntity<ApiResponse<Void>> hide(@PathVariable UUID commentId) {
        commentService.setHidden(commentId, true);
        return ResponseEntity.ok(ApiResponse.success(null, "Comment hidden"));
    }

    @PutMapping("/{commentId}/unhide")
    @Operation(summary = "Unhide a comment (moderation)")
    public ResponseEntity<ApiResponse<Void>> unhide(@PathVariable UUID commentId) {
        commentService.setHidden(commentId, false);
        return ResponseEntity.ok(ApiResponse.success(null, "Comment unhidden"));
    }
}
