package com.movie.identityservice.domain.port;

import com.movie.identityservice.kafka.event.UserRegisteredEvent;
import com.movie.identityservice.kafka.event.UserStatusChangedEvent;

public interface UserEventPublisherPort {

    void publishUserRegistered(UserRegisteredEvent event);

    void publishUserStatusChanged(UserStatusChangedEvent event);
}
