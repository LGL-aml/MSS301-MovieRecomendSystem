package com.movie.iamservice.service.impl;

import com.movie.iamservice.dto.request.LoginRequest;
import com.movie.iamservice.dto.request.RefreshTokenRequest;
import com.movie.iamservice.dto.request.RegisterRequest;
import com.movie.iamservice.dto.request.TokenValidationRequest;
import com.movie.iamservice.dto.response.AuthResponse;
import com.movie.iamservice.dto.response.RegisterResponse;
import com.movie.iamservice.dto.response.TokenValidationResponse;
import com.movie.iamservice.entity.Account;
import com.movie.iamservice.entity.Role;
import com.movie.iamservice.enums.AccountStatus;
import com.movie.iamservice.enums.RoleName;
import com.movie.iamservice.exception.AppException;
import com.movie.iamservice.exception.ErrorCode;
import com.movie.iamservice.kafka.event.UserRegisteredEvent;
import com.movie.iamservice.kafka.event.UserStatusChangedEvent;
import com.movie.iamservice.kafka.producer.UserEventProducer;
import com.movie.iamservice.mapper.AccountMapper;
import com.movie.iamservice.repository.AccountRepository;
import com.movie.iamservice.repository.RoleRepository;
import com.movie.iamservice.security.CustomUserDetails;
import com.movie.iamservice.security.JwtService;
import com.movie.iamservice.service.AuthService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class AuthServiceImpl implements AuthService {

    private final AccountRepository accountRepository;
    private final RoleRepository roleRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final AuthenticationManager authenticationManager;
    private final UserEventProducer userEventProducer;
    private final AccountMapper accountMapper;
    private final UserDetailsService userDetailsService;
    
    @Value("${app.jwt.expiration-ms}")
    private long jwtExpiration;

    @Override
    @Transactional
    public RegisterResponse register(RegisterRequest request) {
        if (accountRepository.existsByEmail(request.getEmail())) {
            throw new AppException(ErrorCode.USER_EXISTED);
        }

        Role userRole = roleRepository.findByName(RoleName.USER)
                .orElseGet(() -> roleRepository.save(Role.builder().name(RoleName.USER).build()));

        Set<Role> roles = new HashSet<>();
        roles.add(userRole);

        Account account = Account.builder()
                .email(request.getEmail())
                .passwordHash(passwordEncoder.encode(request.getPassword()))
                .status(AccountStatus.ACTIVE)
                .roles(roles)
                .build();

        Account savedAccount = accountRepository.save(account);

        RegisterResponse response = accountMapper.toRegisterResponse(savedAccount);
        response.setFullName(request.getFullName());

        // Send Kafka event to user-service
        UserRegisteredEvent event = UserRegisteredEvent.builder()
                .accountId(savedAccount.getId())
                .email(savedAccount.getEmail())
                .fullName(request.getFullName())
                .createdAt(savedAccount.getCreatedAt())
                .build();
        userEventProducer.sendUserRegisteredEvent(event);

        return response;
    }

    @Override
    public AuthResponse login(LoginRequest request) {
        authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(request.getEmail(), request.getPassword())
        );

        Account account = accountRepository.findByEmail(request.getEmail())
                .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND));

        CustomUserDetails userDetails = new CustomUserDetails(account);
        
        List<String> roleNames = account.getRoles().stream()
                .map(r -> r.getName().name())
                .collect(Collectors.toList());

        String accessToken = jwtService.generateAccessToken(userDetails, account.getId().toString(), roleNames);
        String refreshToken = jwtService.generateRefreshToken(userDetails, account.getId().toString(), roleNames);

        return AuthResponse.builder()
                .accessToken(accessToken)
                .refreshToken(refreshToken)
                .tokenType("Bearer")
                .expiresIn(jwtExpiration)
                .accountId(account.getId())
                .email(account.getEmail())
                .roles(new HashSet<>(roleNames))
                .build();
    }

    @Override
    public TokenValidationResponse validateToken(TokenValidationRequest request) {
        boolean isValid = jwtService.isTokenValid(request.getToken());
        
        if (!isValid) {
            return TokenValidationResponse.builder().valid(false).build();
        }
        
        String email = jwtService.extractUsername(request.getToken());
        List<String> roles = jwtService.extractRoles(request.getToken());
        String accountId = jwtService.extractAccountId(request.getToken());
        
        return TokenValidationResponse.builder()
                .valid(true)
                .accountId(java.util.UUID.fromString(accountId))
                .email(email)
                .roles(new HashSet<>(roles))
                .build();
    }

    @Override
    public AuthResponse refreshToken(RefreshTokenRequest request) {
        String email = jwtService.extractUsername(request.getRefreshToken());
        
        if (email == null) {
            throw new AppException(ErrorCode.TOKEN_INVALID);
        }
        
        UserDetails userDetails = userDetailsService.loadUserByUsername(email);
        
        if (!jwtService.isTokenValid(request.getRefreshToken(), userDetails)) {
            throw new AppException(ErrorCode.TOKEN_INVALID);
        }
        
        Account account = accountRepository.findByEmail(email)
                .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND));
                
        List<String> roleNames = account.getRoles().stream()
                .map(r -> r.getName().name())
                .collect(Collectors.toList());

        String newAccessToken = jwtService.generateAccessToken(userDetails, account.getId().toString(), roleNames);
        String newRefreshToken = jwtService.generateRefreshToken(userDetails, account.getId().toString(), roleNames);

        return AuthResponse.builder()
                .accessToken(newAccessToken)
                .refreshToken(newRefreshToken)
                .tokenType("Bearer")
                .expiresIn(jwtExpiration)
                .accountId(account.getId())
                .email(account.getEmail())
                .roles(new HashSet<>(roleNames))
                .build();
    }

    @Override
    @Transactional
    public void updateAccountStatus(java.util.UUID accountId, String statusStr) {
        Account account = accountRepository.findById(accountId)
                .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND));

        AccountStatus newStatus;
        try {
            newStatus = AccountStatus.valueOf(statusStr.toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new AppException(ErrorCode.INVALID_STATUS);
        }

        account.setStatus(newStatus);
        accountRepository.save(account);

        // Send Kafka event to sync with user-service
        UserStatusChangedEvent event = UserStatusChangedEvent.builder()
                .accountId(accountId)
                .status(newStatus.name())
                .build();
        userEventProducer.sendUserStatusChangedEvent(event);
    }
}
