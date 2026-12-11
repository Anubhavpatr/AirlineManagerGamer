package com.airlinemanager.auth.config;

import com.airlinemanager.auth.adapter.out.messaging.IdentityTopics;
import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

/** Dev-time topic declaration. In prod topics come from IaC (auto.create.topics.enable=false). */
@Configuration
class KafkaTopicConfig {

    @Bean
    NewTopic identityUserEventsTopic(@Value("${app.kafka.topics.partitions:3}") int partitions,
                                     @Value("${app.kafka.topics.replicas:1}") short replicas) {
        return TopicBuilder.name(IdentityTopics.USER_EVENTS).partitions(partitions).replicas(replicas).build();
    }
}
