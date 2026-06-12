package com.movie.iamservice.service;

import com.movie.iamservice.dto.request.LoginRequest;
import com.movie.iamservice.dto.request.AdminCreateAccountRequest;
import com.movie.iamservice.dto.request.RefreshTokenRequest;
import com.movie.iamservice.dto.request.RegisterRequest;
import com.movie.iamservice.dto.request.TokenValidationRequest;
import com.movie.iamservice.dto.response.AuthResponse;
import com.movie.iamservice.dto.response.RegisterResponse;
import com.movie.iamservice.dto.response.TokenValidationResponse;

public interface AuthService {
    RegisterResponse register(RegisterRequest request);
    RegisterResponse createAccountByAdmin(AdminCreateAccountRequest request);
    AuthResponse login(LoginRequest request);
    TokenValidationResponse validateToken(TokenValidationRequest request);
    AuthResponse refreshToken(RefreshTokenRequest request);
    void updateAccountStatus(java.util.UUID accountId, String status);
}
