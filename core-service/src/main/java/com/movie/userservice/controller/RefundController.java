package com.movie.userservice.controller;

import com.movie.userservice.dto.request.RefundRequestCreateRequest;
import com.movie.userservice.dto.response.ApiResponse;
import com.movie.userservice.dto.response.RefundRequestResponse;
import com.movie.userservice.service.RefundService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/refunds")
@RequiredArgsConstructor
@Tag(name = "Refunds", description = "User refund requests (manual bank transfer, admin-approved)")
public class RefundController {

    private final RefundService refundService;

    @PostMapping
    @Operation(summary = "Request a refund for a successful payment")
    public ResponseEntity<ApiResponse<RefundRequestResponse>> create(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody RefundRequestCreateRequest request) {
        UUID userId = UUID.fromString(jwt.getSubject());
        return ResponseEntity.ok(ApiResponse.success(
                refundService.create(userId, request),
                "Refund request submitted"));
    }

    @GetMapping("/my")
    @Operation(summary = "List current user's refund requests")
    public ResponseEntity<ApiResponse<List<RefundRequestResponse>>> listMine(
            @AuthenticationPrincipal Jwt jwt) {
        UUID userId = UUID.fromString(jwt.getSubject());
        return ResponseEntity.ok(ApiResponse.success(refundService.listMine(userId), "Success"));
    }
}
