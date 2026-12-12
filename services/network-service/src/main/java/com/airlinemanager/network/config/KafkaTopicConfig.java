package com.airlinemanager.network.config;

import com.airlinemanager.network.adapter.in.messaging.WalletEvents;
import com.airlinemanager.network.adapter.out.messaging.NetworkTopics;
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
    NewTopic routeEventsTopic() {
        return TopicBuilder.name(NetworkTopics.ROUTE_EVENTS).partitions(partitions).replicas(replicas).build();
    }

    @Bean
    NewTopic hubEventsTopic() {
        return TopicBuilder.name(NetworkTopics.HUB_EVENTS).partitions(partitions).replicas(replicas).build();
    }

    /**
     * Owned by wallet-service (ADR 0006), declared here too with the same settings: the outbox relay
     * stops its batch on a failed send, so without the topic this service's own route events would
     * wait until wallet-service has started once. Declaring an existing topic is a no-op.
     */
    @Bean
    NewTopic walletCommandsTopic() {
        return TopicBuilder.name(NetworkTopics.WALLET_COMMANDS).partitions(partitions).replicas(replicas).build();
    }

    /** Same partition count as the source topic: dead letters keep their partition. */
    @Bean
    NewTopic walletEventsDeadLetterTopic(@Value("${spring.kafka.consumer.group-id}") String group) {
        return TopicBuilder.name(KafkaConsumerConfig.deadLetterTopic(WalletEvents.WALLET_EVENTS_TOPIC, group))
                .partitions(partitions).replicas(replicas).build();
    }
}
