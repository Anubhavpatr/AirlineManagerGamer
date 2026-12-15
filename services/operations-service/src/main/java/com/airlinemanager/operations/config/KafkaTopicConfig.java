package com.airlinemanager.operations.config;

import com.airlinemanager.operations.adapter.in.messaging.ConsumedTopics;
import com.airlinemanager.operations.adapter.out.messaging.OperationsTopics;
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

    @Value("${spring.kafka.consumer.group-id}")
    String group;

    @Bean
    NewTopic marketEventsTopic() {
        return topic(OperationsTopics.MARKET_EVENTS);
    }

    @Bean
    NewTopic resultEventsTopic() {
        return topic(OperationsTopics.RESULT_EVENTS);
    }

    /**
     * Owned by wallet-service (ADR 0006), declared here too with the same settings: the outbox relay
     * holds back this service's rows until the topic exists. Declaring an existing topic is a no-op.
     */
    @Bean
    NewTopic walletCommandsTopic() {
        return topic(OperationsTopics.WALLET_COMMANDS);
    }

    /** Dead-letter topics of the four consumed topics; same partition count, so dead letters keep their partition. */
    @Bean
    NewTopic routeEventsDeadLetterTopic() {
        return topic(KafkaConsumerConfig.deadLetterTopic(ConsumedTopics.ROUTE_EVENTS, group));
    }

    @Bean
    NewTopic aircraftEventsDeadLetterTopic() {
        return topic(KafkaConsumerConfig.deadLetterTopic(ConsumedTopics.AIRCRAFT_EVENTS, group));
    }

    @Bean
    NewTopic worldEventsDeadLetterTopic() {
        return topic(KafkaConsumerConfig.deadLetterTopic(ConsumedTopics.WORLD_EVENTS, group));
    }

    @Bean
    NewTopic researchEventsDeadLetterTopic() {
        return topic(KafkaConsumerConfig.deadLetterTopic(ConsumedTopics.RESEARCH_EVENTS, group));
    }

    @Bean
    NewTopic loanEventsDeadLetterTopic() {
        return topic(KafkaConsumerConfig.deadLetterTopic(ConsumedTopics.LOAN_EVENTS, group));
    }

    @Bean
    NewTopic workforceEventsDeadLetterTopic() {
        return topic(KafkaConsumerConfig.deadLetterTopic(ConsumedTopics.WORKFORCE_EVENTS, group));
    }

    @Bean
    NewTopic standingEventsDeadLetterTopic() {
        return topic(KafkaConsumerConfig.deadLetterTopic(ConsumedTopics.STANDING_EVENTS, group));
    }

    @Bean
    NewTopic walletEventsDeadLetterTopic() {
        return topic(KafkaConsumerConfig.deadLetterTopic(ConsumedTopics.WALLET_EVENTS, group));
    }

    @Bean
    NewTopic cargoServicesEventsDeadLetterTopic() {
        return topic(KafkaConsumerConfig.deadLetterTopic(ConsumedTopics.CARGO_SERVICES_EVENTS, group));
    }

    private NewTopic topic(String name) {
        return TopicBuilder.name(name).partitions(partitions).replicas(replicas).build();
    }
}
