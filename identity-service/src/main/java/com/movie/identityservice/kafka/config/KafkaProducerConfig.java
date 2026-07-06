package com.movie.identityservice.kafka.config;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

@Configuration
public class KafkaProducerConfig {
    
    @Bean
    public NewTopic userRegisteredTopic() {
        return TopicBuilder.name("user.registered")
                .partitions(1)
                .replicas(1)
                .build();
    }

    @Bean
    public NewTopic userStatusChangedTopic() {
        return TopicBuilder.name("user.status.changed")
                .partitions(1)
                .replicas(1)
                .build();
    }
}
