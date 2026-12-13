package com.airlinemanager.fleet.config;

import com.airlinemanager.fleet.adapter.in.messaging.ConsumedTopics;
import com.airlinemanager.fleet.adapter.out.messaging.FleetTopics;
import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaAdmin;

/** Dev-time topic declarations. In prod topics come from IaC (auto.create.topics.enable=false). */
@Configuration
class KafkaTopicConfig {

    @Value("${app.kafka.topics.partitions:3}")
    int partitions;

    @Value("${app.kafka.topics.replicas:1}")
    short replicas;

    @Bean
    NewTopic aircraftEventsTopic() {
        return topic(FleetTopics.AIRCRAFT_EVENTS);
    }

    /**
     * Owned by wallet-service (ADR 0006), declared here too with the same settings so the outbox relay
     * never waits for wallet-service to start once. Declaring an existing topic is a no-op.
     */
    @Bean
    NewTopic walletCommandsTopic() {
        return topic(FleetTopics.WALLET_COMMANDS);
    }

    /** Dead-letter topics, same partition count as their source topics. */
    @Bean
    KafkaAdmin.NewTopics deadLetterTopics(@Value("${spring.kafka.consumer.group-id}") String group) {
        return new KafkaAdmin.NewTopics(
                topic(KafkaConsumerConfig.deadLetterTopic(ConsumedTopics.WALLET_EVENTS, group)),
                topic(KafkaConsumerConfig.deadLetterTopic(ConsumedTopics.ROUTE_EVENTS, group)),
                topic(KafkaConsumerConfig.deadLetterTopic(ConsumedTopics.WORLD_EVENTS, group)),
                topic(KafkaConsumerConfig.deadLetterTopic(ConsumedTopics.RESEARCH_EVENTS, group)));
    }

    private NewTopic topic(String name) {
        return TopicBuilder.name(name).partitions(partitions).replicas(replicas).build();
    }
}
