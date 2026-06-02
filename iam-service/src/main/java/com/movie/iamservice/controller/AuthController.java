package com.movie.iamservice.controller;

import com.movie.iamservice.dto.request.LoginRequest;
import com.movie.iamservice.dto.request.RefreshTokenRequest;
import com.movie.iamservice.dto.request.RegisterRequest;
import com.movie.iamservice.dto.request.TokenValidationRequest;
import com.movie.iamservice.dto.response.ApiResponse;
import com.movie.iamservice.dto.response.AuthResponse;
import com.movie.iamservice.dto.response.RegisterResponse;
import com.movie.iamservice.dto.response.TokenValidationResponse;
import com.movie.iamservice.service.AuthService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/iam/auth")
@RequiredArgsConstructor
@Tag(name = "Authentication", description = "Authentication and Authorization APIs")
public class AuthController {

    private final AuthService authService;

    @PostMapping("/register")
    @Operation(summary = "Register new account")
    public ResponseEntity<ApiResponse<RegisterResponse>> register(@Valid @RequestBody RegisterRequest request) {
        RegisterResponse response = authService.register(request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success(response, "User registered successfully"));
    }

    @PostMapping("/login")
    @Operation(summary = "Login to account")
    public ResponseEntity<ApiResponse<AuthResponse>> login(@Valid @RequestBody LoginRequest request) {
        AuthResponse response = authService.login(request);
        return ResponseEntity.ok(ApiResponse.success(response, "Login successful"));
    }

    @PostMapping("/validate-token")
    @Operation(summary = "Validate access token")
    public ResponseEntity<ApiResponse<TokenValidationResponse>> validateToken(@Valid @RequestBody TokenValidationRequest request) {
        TokenValidationResponse response = authService.validateToken(request);
        return ResponseEntity.ok(ApiResponse.success(response, "Token validated"));
    }

    @PostMapping("/refresh-token")
    @Operation(summary = "Refresh access token")
    public ResponseEntity<ApiResponse<AuthResponse>> refreshToken(@Valid @RequestBody RefreshTokenRequest request) {
        AuthResponse response = authService.refreshToken(request);
        return ResponseEntity.ok(ApiResponse.success(response, "Token refreshed successfully"));
    }
    
    @GetMapping("/me")
    @Operation(summary = "Get current user information (Requires Auth)")
    public ResponseEntity<ApiResponse<String>> me() {
        return ResponseEntity.ok(ApiResponse.success("You are authenticated", "Success"));
    }
}
