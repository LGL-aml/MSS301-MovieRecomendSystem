package com.movie.identityservice.kafka.producer;

import com.movie.identityservice.kafka.event.UserRegisteredEvent;
import com.movie.identityservice.kafka.event.UserStatusChangedEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
@Slf4j
public class UserEventProducer {

    private final KafkaTemplate<String, Object> kafkaTemplate;
    
    public void sendUserRegisteredEvent(UserRegisteredEvent event) {
        log.info("Sending user registered event: {}", event);
        kafkaTemplate.send("user.registered", event.getAccountId().toString(), event);
    }

    public void sendUserStatusChangedEvent(UserStatusChangedEvent event) {
        log.info("Sending user status changed event: {}", event);
        kafkaTemplate.send("user.status.changed", event.getAccountId().toString(), event);
    }
}
