package com.airlinemanager.world.config;

import com.airlinemanager.world.adapter.out.messaging.WorldTopics;
import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

/** Dev-time topic declarations. In prod topics come from IaC (auto.create.topics.enable=false). */
@Configuration
class KafkaTopicConfig {

    @Value("${app.kafka.topics.partitions:3}")
    int partitions;

    @Value("${app.kafka.topics.replicas:1}")
    short replicas;

    @Bean
    NewTopic worldEventsTopic() {
        return TopicBuilder.name(WorldTopics.WORLD_EVENTS).partitions(partitions).replicas(replicas).build();
    }
}
