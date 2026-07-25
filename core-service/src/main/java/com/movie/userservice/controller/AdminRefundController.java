package com.movie.userservice.controller;

import com.movie.userservice.dto.request.RefundDecisionRequest;
import com.movie.userservice.dto.response.ApiResponse;
import com.movie.userservice.dto.response.RefundRequestResponse;
import com.movie.userservice.enums.RefundStatus;
import com.movie.userservice.service.RefundService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.UUID;

@RestController
@RequestMapping("/api/admin/billing/refunds")
@RequiredArgsConstructor
@Tag(name = "Admin Refunds", description = "Review, approve/reject and export refund requests")
public class AdminRefundController {

    private final RefundService refundService;

    @GetMapping
    @Operation(summary = "List refund requests (filter by status and created-date range)")
    public ResponseEntity<ApiResponse<Page<RefundRequestResponse>>> list(
            @RequestParam(required = false) RefundStatus status,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(ApiResponse.success(
                refundService.listForAdmin(status, from, to,
                        PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt"))),
                "Success"));
    }

    @PostMapping("/{refundId}/approve")
    @Operation(summary = "Approve a refund request (marks payment REFUNDED and cancels the linked subscription)")
    public ResponseEntity<ApiResponse<RefundRequestResponse>> approve(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID refundId,
            @RequestBody(required = false) RefundDecisionRequest request) {
        UUID adminId = UUID.fromString(jwt.getSubject());
        return ResponseEntity.ok(ApiResponse.success(
                refundService.approve(refundId, adminId, request), "Approved"));
    }

    @PostMapping("/{refundId}/reject")
    @Operation(summary = "Reject a refund request (admin note is required)")
    public ResponseEntity<ApiResponse<RefundRequestResponse>> reject(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID refundId,
            @RequestBody(required = false) RefundDecisionRequest request) {
        UUID adminId = UUID.fromString(jwt.getSubject());
        return ResponseEntity.ok(ApiResponse.success(
                refundService.reject(refundId, adminId, request), "Rejected"));
    }

    @GetMapping("/export")
    @Operation(summary = "Export refund requests to .xlsx (same filters as the list)")
    public ResponseEntity<byte[]> export(
            @RequestParam(required = false) RefundStatus status,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        byte[] workbook = refundService.exportXlsx(status, from, to);
        String fileName = "refunds-" + LocalDate.now().format(DateTimeFormatter.ISO_DATE) + ".xlsx";
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + fileName + "\"")
                .contentType(MediaType.parseMediaType(
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(workbook);
    }
}
