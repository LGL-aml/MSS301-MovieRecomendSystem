package com.movie.userservice.kafka.consumer;

import com.movie.userservice.dto.request.CreateUserProfileRequest;
import com.movie.userservice.kafka.event.UserRegisteredEvent;
import com.movie.userservice.service.UserProfileService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
public class UserRegisteredConsumer {

    private final UserProfileService userProfileService;

    @KafkaListener(topics = "user.registered", groupId = "user-service-group")
    public void consume(UserRegisteredEvent event) {
        log.info("Received user registered event for accountId: {}", event.getAccountId());
        try {
            CreateUserProfileRequest request = CreateUserProfileRequest.builder()
                    .accountId(event.getAccountId())
                    .email(event.getEmail())
                    .fullName(event.getFullName())
                    .build();
            userProfileService.createProfile(request);
            log.info("Successfully created user profile for accountId: {}", event.getAccountId());
        } catch (Exception e) {
            log.error("Failed to process user registered event for accountId: {}. Reason: {}", event.getAccountId(), e.getMessage());
        }
    }
}
