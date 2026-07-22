package com.movie.userservice.controller;

import com.movie.userservice.dto.request.ReviewAppealRequest;
import com.movie.userservice.dto.request.SubmitAppealRequest;
import com.movie.userservice.dto.response.ApiResponse;
import com.movie.userservice.dto.response.AppealResponse;
import com.movie.userservice.enums.AppealStatus;
import com.movie.userservice.service.AppealService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequiredArgsConstructor
@Tag(name = "Account Appeals", description = "Khiếu nại khoá tài khoản")
public class AccountAppealController {

    private final AppealService appealService;

    // ===== User (đang bị khoá) =====

    @GetMapping("/api/users/me/appeals")
    @Operation(summary = "Khiếu nại gần nhất của tôi")
    public ResponseEntity<ApiResponse<AppealResponse>> myLatestAppeal() {
        return ResponseEntity.ok(ApiResponse.success(appealService.getMyLatestAppeal(), "Success"));
    }

    @PostMapping("/api/users/me/appeals")
    @Operation(summary = "Gửi khiếu nại")
    public ResponseEntity<ApiResponse<AppealResponse>> submitAppeal(
            @Valid @RequestBody SubmitAppealRequest request) {
        return ResponseEntity.ok(ApiResponse.success(appealService.submitAppeal(request), "Đã gửi khiếu nại"));
    }

    // ===== Admin =====

    @GetMapping("/api/admin/appeals")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Danh sách khiếu nại (Admin)")
    public ResponseEntity<ApiResponse<Page<AppealResponse>>> listAppeals(
            @RequestParam(required = false) AppealStatus status,
            Pageable pageable) {
        return ResponseEntity.ok(ApiResponse.success(appealService.listAppeals(status, pageable), "Success"));
    }

    @GetMapping("/api/admin/appeals/pending-count")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Số khiếu nại chờ xử lý (Admin)")
    public ResponseEntity<ApiResponse<Long>> pendingCount() {
        return ResponseEntity.ok(ApiResponse.success(appealService.pendingCount(), "Success"));
    }

    @PostMapping("/api/admin/appeals/{id}/approve")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Duyệt khiếu nại — mở khoá (Admin)")
    public ResponseEntity<ApiResponse<AppealResponse>> approve(
            @PathVariable UUID id,
            @Valid @RequestBody(required = false) ReviewAppealRequest request) {
        return ResponseEntity.ok(ApiResponse.success(appealService.approve(id, request), "Đã duyệt khiếu nại"));
    }

    @PostMapping("/api/admin/appeals/{id}/reject")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Từ chối khiếu nại — vô hiệu hoá (Admin)")
    public ResponseEntity<ApiResponse<AppealResponse>> reject(
            @PathVariable UUID id,
            @Valid @RequestBody(required = false) ReviewAppealRequest request) {
        return ResponseEntity.ok(ApiResponse.success(appealService.reject(id, request), "Đã từ chối khiếu nại"));
    }
}
