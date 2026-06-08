package com.movie.userservice.kafka.consumer;

import com.movie.userservice.dto.request.UpdateUserStatusRequest;
import com.movie.userservice.enums.UserStatus;
import com.movie.userservice.kafka.event.UserStatusChangedEvent;
import com.movie.userservice.service.UserProfileService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
public class UserStatusChangedConsumer {

    private final UserProfileService userProfileService;

    @KafkaListener(topics = "user.status.changed", groupId = "user-service-group")
    public void consume(UserStatusChangedEvent event) {
        log.info("Received user status changed event for accountId: {}, status: {}", event.getAccountId(), event.getStatus());
        try {
            UserStatus status = UserStatus.valueOf(event.getStatus().toUpperCase());
            UpdateUserStatusRequest request = new UpdateUserStatusRequest(status);
            userProfileService.updateStatus(event.getAccountId(), request);
            log.info("Successfully updated user profile status for accountId: {}", event.getAccountId());
        } catch (IllegalArgumentException e) {
            log.error("Invalid user status received in event: {}. Reason: {}", event.getStatus(), e.getMessage());
        } catch (Exception e) {
            log.error("Failed to process user status changed event for accountId: {}. Reason: {}", event.getAccountId(), e.getMessage());
        }
    }
}
