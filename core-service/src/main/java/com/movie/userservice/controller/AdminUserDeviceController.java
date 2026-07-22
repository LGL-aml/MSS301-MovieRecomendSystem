package com.movie.userservice.controller;

import com.movie.userservice.dto.request.AdminDeviceActionRequest;
import com.movie.userservice.dto.response.AdminDeviceActionResponse;
import com.movie.userservice.dto.response.AdminDeviceListResponse;
import com.movie.userservice.dto.response.AdminDeviceSummaryResponse;
import com.movie.userservice.dto.response.ApiResponse;
import com.movie.userservice.service.AdminDeviceService;
import com.movie.userservice.util.JwtUserContext;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/users/admin")
@RequiredArgsConstructor
@Tag(name = "Admin Devices", description = "Administrative device and session management")
public class AdminUserDeviceController {

    private final AdminDeviceService adminDeviceService;

    @GetMapping("/device-summaries")
    @Operation(summary = "Get active device quota summaries for admin user rows")
    public ResponseEntity<ApiResponse<List<AdminDeviceSummaryResponse>>> summaries(
            @RequestParam List<UUID> accountIds) {
        JwtUserContext.verifyAdminRole();
        return ResponseEntity.ok(ApiResponse.success(
                adminDeviceService.summaries(accountIds), "Success"));
    }

    @GetMapping("/profiles/{accountId}/devices")
    @Operation(summary = "Get active devices and recent login history for one account")
    public ResponseEntity<ApiResponse<AdminDeviceListResponse>> list(@PathVariable UUID accountId) {
        JwtUserContext.verifyAdminRole();
        return ResponseEntity.ok(ApiResponse.success(adminDeviceService.list(accountId), "Success"));
    }

    @DeleteMapping("/profiles/{accountId}/devices/{deviceRecordId}")
    @Operation(summary = "Revoke one application and Keycloak session")
    public ResponseEntity<ApiResponse<AdminDeviceActionResponse>> revoke(
            @PathVariable UUID accountId,
            @PathVariable UUID deviceRecordId,
            @Valid @RequestBody AdminDeviceActionRequest request) {
        JwtUserContext.verifyAdminRole();
        return ResponseEntity.ok(ApiResponse.success(
                adminDeviceService.revoke(accountId, deviceRecordId, request.reason()),
                "Device revoked"));
    }

    @PostMapping("/profiles/{accountId}/devices/revoke-all")
    @Operation(summary = "Revoke all application and Keycloak sessions for one account")
    public ResponseEntity<ApiResponse<AdminDeviceActionResponse>> revokeAll(
            @PathVariable UUID accountId,
            @Valid @RequestBody AdminDeviceActionRequest request) {
        JwtUserContext.verifyAdminRole();
        return ResponseEntity.ok(ApiResponse.success(
                adminDeviceService.revokeAll(accountId, request.reason()),
                "All devices revoked"));
    }
}
