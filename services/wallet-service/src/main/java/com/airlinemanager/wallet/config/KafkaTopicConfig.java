package com.airlinemanager.wallet.config;

import com.airlinemanager.wallet.adapter.in.messaging.PlayerEvents;
import com.airlinemanager.wallet.adapter.in.messaging.WalletCommands;
import com.airlinemanager.wallet.adapter.out.messaging.WalletTopics;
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
    NewTopic walletEventsTopic() {
        return TopicBuilder.name(WalletTopics.WALLET_EVENTS).partitions(partitions).replicas(replicas).build();
    }

    /** Same partition count as the source topic: dead letters keep their partition. */
    @Bean
    NewTopic playerEventsDeadLetterTopic(@Value("${spring.kafka.consumer.group-id}") String group) {
        return TopicBuilder.name(KafkaConsumerConfig.deadLetterTopic(PlayerEvents.PLAYER_EVENTS_TOPIC, group))
                .partitions(partitions).replicas(replicas).build();
    }

    /** Credit and debit requests, keyed by player id. Owned by this service (ADR 0006). */
    @Bean
    NewTopic walletCommandsTopic() {
        return TopicBuilder.name(WalletCommands.WALLET_COMMANDS_TOPIC).partitions(partitions).replicas(replicas).build();
    }

    @Bean
    NewTopic walletCommandsDeadLetterTopic(@Value("${spring.kafka.consumer.group-id}") String group) {
        return TopicBuilder.name(KafkaConsumerConfig.deadLetterTopic(WalletCommands.WALLET_COMMANDS_TOPIC, group))
                .partitions(partitions).replicas(replicas).build();
    }
}
