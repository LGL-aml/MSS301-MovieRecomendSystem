package com.movie.userservice.controller;

import com.movie.userservice.dto.response.ApiResponse;
import com.movie.userservice.dto.response.AuditLogResponse;
import com.movie.userservice.entity.AuditLog;
import com.movie.userservice.repository.AuditLogRepository;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/audit-logs")
@RequiredArgsConstructor
@Tag(name = "Audit Log", description = "Admin audit trail")
public class AdminAuditController {

    private final AuditLogRepository auditLogRepository;

    @GetMapping
    @Operation(summary = "List audit log entries (most recent first)")
    public ResponseEntity<ApiResponse<Page<AuditLogResponse>>> list(
            @PageableDefault(size = 30) Pageable pageable) {
        Page<AuditLogResponse> page = auditLogRepository.findAllByOrderByCreatedAtDesc(pageable)
                .map(this::toResponse);
        return ResponseEntity.ok(ApiResponse.success(page, "Success"));
    }

    private AuditLogResponse toResponse(AuditLog a) {
        return new AuditLogResponse(a.getId(), a.getActorAccountId(), a.getAction(),
                a.getEntityType(), a.getEntityId(), a.getDetail(), a.getCreatedAt());
    }
}
