package com.movie.userservice.kafka.consumer;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.movie.userservice.dto.request.CreateUserProfileRequest;
import com.movie.userservice.kafka.event.UserRegisteredEvent;
import com.movie.userservice.service.UserProfileService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "app.kafka.enabled", havingValue = "true", matchIfMissing = true)
@RequiredArgsConstructor
@Slf4j
public class UserRegisteredConsumer {

    private final UserProfileService userProfileService;
    private final ObjectMapper objectMapper;

    @KafkaListener(topics = "user.registered", groupId = "user-service-group")
    public void consume(String payload) {
        try {
            UserRegisteredEvent event = objectMapper.readValue(payload, UserRegisteredEvent.class);
            log.info("Received user registered event for accountId: {}", event.getAccountId());
            CreateUserProfileRequest request = CreateUserProfileRequest.builder()
                    .accountId(event.getAccountId())
                    .email(event.getEmail())
                    .fullName(event.getFullName())
                    .role(parseRole(event.getRole()))
                    .build();
            userProfileService.createProfile(request);
            log.info("Successfully created user profile for accountId: {}", event.getAccountId());
        } catch (Exception e) {
            log.error("Failed to process user registered event payload: {}. Reason: {}", payload, e.getMessage());
        }
    }

    private com.movie.userservice.enums.UserRole parseRole(String role) {
        if (role == null || role.isBlank()) {
            return com.movie.userservice.enums.UserRole.USER;
        }
        try {
            return com.movie.userservice.enums.UserRole.valueOf(role.trim().toUpperCase());
        } catch (IllegalArgumentException ex) {
            return com.movie.userservice.enums.UserRole.USER;
        }
    }
}
