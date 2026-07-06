package com.movie.identityservice.infrastructure.kafka;

import com.movie.identityservice.domain.port.UserEventPublisherPort;
import com.movie.identityservice.kafka.event.UserRegisteredEvent;
import com.movie.identityservice.kafka.event.UserStatusChangedEvent;
import com.movie.identityservice.kafka.producer.UserEventProducer;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class KafkaUserEventPublisher implements UserEventPublisherPort {

    private final UserEventProducer userEventProducer;

    @Override
    public void publishUserRegistered(UserRegisteredEvent event) {
        userEventProducer.sendUserRegisteredEvent(event);
    }

    @Override
    public void publishUserStatusChanged(UserStatusChangedEvent event) {
        userEventProducer.sendUserStatusChangedEvent(event);
    }
}
