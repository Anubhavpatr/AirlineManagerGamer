package com.airlinemanager.player.config;

import com.airlinemanager.player.adapter.in.messaging.IdentityEvents;
import com.airlinemanager.player.adapter.out.messaging.PlayerTopics;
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
    NewTopic playerEventsTopic() {
        return TopicBuilder.name(PlayerTopics.PLAYER_EVENTS).partitions(partitions).replicas(replicas).build();
    }

    /** Same partition count as the source topic: dead letters keep their partition. */
    @Bean
    NewTopic userEventsDeadLetterTopic(@Value("${spring.kafka.consumer.group-id}") String group) {
        return TopicBuilder.name(KafkaConsumerConfig.deadLetterTopic(IdentityEvents.USER_EVENTS_TOPIC, group))
                .partitions(partitions).replicas(replicas).build();
    }
}
