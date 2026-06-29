package com.movie.userservice.kafka.consumer;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.movie.userservice.dto.request.UpdateUserStatusRequest;
import com.movie.userservice.enums.UserStatus;
import com.movie.userservice.kafka.event.UserStatusChangedEvent;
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
public class UserStatusChangedConsumer {

    private final UserProfileService userProfileService;
    private final ObjectMapper objectMapper;

    @KafkaListener(topics = "user.status.changed", groupId = "user-service-group")
    public void consume(String payload) {
        try {
            UserStatusChangedEvent event = objectMapper.readValue(payload, UserStatusChangedEvent.class);
            log.info("Received user status changed event for accountId: {}, status: {}", event.getAccountId(), event.getStatus());
            UserStatus status = UserStatus.valueOf(event.getStatus().toUpperCase());
            UpdateUserStatusRequest request = new UpdateUserStatusRequest(status);
            userProfileService.updateStatus(event.getAccountId(), request);
            log.info("Successfully updated user profile status for accountId: {}", event.getAccountId());
        } catch (IllegalArgumentException e) {
            log.error("Invalid user status received in event payload: {}. Reason: {}", payload, e.getMessage());
        } catch (Exception e) {
            log.error("Failed to process user status changed event payload: {}. Reason: {}", payload, e.getMessage());
        }
    }
}
