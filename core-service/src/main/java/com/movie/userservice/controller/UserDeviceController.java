package com.movie.userservice.controller;

import com.movie.userservice.dto.request.DeviceRegisterRequest;
import com.movie.userservice.dto.response.ApiResponse;
import com.movie.userservice.dto.response.DeviceListResponse;
import com.movie.userservice.dto.response.UserDeviceResponse;
import com.movie.userservice.service.UserDeviceService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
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

import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/users/devices")
@RequiredArgsConstructor
@Tag(name = "Devices", description = "Signed-in device management (tier-based max devices)")
public class UserDeviceController {

    private final UserDeviceService deviceService;

    @PostMapping("/register")
    @Operation(summary = "Register the calling device; 409 when the device limit is reached")
    public ResponseEntity<ApiResponse<UserDeviceResponse>> register(
            @Valid @RequestBody DeviceRegisterRequest request,
            HttpServletRequest httpRequest) {
        return ResponseEntity.ok(ApiResponse.success(
                deviceService.register(request, clientUserAgent(httpRequest), clientIp(httpRequest)),
                "Device registered"));
    }

    @PostMapping("/replace")
    @Operation(summary = "Replace the least-recently-active device when the account is at its quota")
    public ResponseEntity<ApiResponse<UserDeviceResponse>> replace(
            @Valid @RequestBody DeviceRegisterRequest request,
            HttpServletRequest httpRequest) {
        return ResponseEntity.ok(ApiResponse.success(
                deviceService.replaceOldest(request, clientUserAgent(httpRequest), clientIp(httpRequest)),
                "Device replaced"));
    }

    @PostMapping("/heartbeat")
    @Operation(summary = "Heartbeat; returns active=false when the device has been revoked")
    public ResponseEntity<ApiResponse<Map<String, Boolean>>> heartbeat(@RequestParam String deviceId) {
        return ResponseEntity.ok(ApiResponse.success(
                Map.of("active", deviceService.touch(deviceId)), "Success"));
    }

    @GetMapping
    @Operation(summary = "List active devices, recent login history, and the account's device quota")
    public ResponseEntity<ApiResponse<DeviceListResponse>> list(
            @RequestParam(required = false) String currentDeviceId) {
        return ResponseEntity.ok(ApiResponse.success(deviceService.list(currentDeviceId), "Success"));
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Revoke a device (forces sign-out on that device)")
    public ResponseEntity<ApiResponse<Void>> revoke(@PathVariable UUID id) {
        deviceService.revoke(id);
        return ResponseEntity.ok(ApiResponse.success(null, "Device revoked"));
    }

    @PostMapping("/revoke-others")
    @Operation(summary = "Revoke every active device except the calling browser")
    public ResponseEntity<ApiResponse<Map<String, Long>>> revokeOthers(@RequestParam String deviceId) {
        long revokedCount = deviceService.revokeOthers(deviceId);
        return ResponseEntity.ok(ApiResponse.success(
                Map.of("revoked_count", revokedCount), "Other devices revoked"));
    }

    @DeleteMapping
    @Operation(summary = "Sign out the calling device and retain it in recent login history")
    public ResponseEntity<ApiResponse<Void>> unregister(@RequestParam String deviceId) {
        deviceService.unregister(deviceId);
        return ResponseEntity.ok(ApiResponse.success(null, "Device unregistered"));
    }

    private String clientUserAgent(HttpServletRequest request) {
        String userAgent = request.getHeader("User-Agent");
        return userAgent != null && userAgent.length() > 500 ? userAgent.substring(0, 500) : userAgent;
    }

    private String clientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }
}
