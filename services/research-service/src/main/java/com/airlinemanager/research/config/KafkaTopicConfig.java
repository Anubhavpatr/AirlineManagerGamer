package com.airlinemanager.research.config;

import com.airlinemanager.research.adapter.in.messaging.ConsumedTopics;
import com.airlinemanager.research.adapter.out.messaging.ResearchTopics;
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
    NewTopic researchEventsTopic() {
        return topic(ResearchTopics.RESEARCH_EVENTS);
    }

    /**
     * Owned by wallet-service (ADR 0006), declared here too with the same settings: the outbox relay
     * holds back this service's rows until the topic exists. Declaring an existing topic is a no-op.
     */
    @Bean
    NewTopic walletCommandsTopic() {
        return topic(ResearchTopics.WALLET_COMMANDS);
    }

    /** Dead-letter topics of the three consumed topics; same partition count, so dead letters keep their partition. */
    @Bean
    NewTopic playerEventsDeadLetterTopic() {
        return topic(KafkaConsumerConfig.deadLetterTopic(ConsumedTopics.PLAYER_EVENTS, group));
    }

    @Bean
    NewTopic worldEventsDeadLetterTopic() {
        return topic(KafkaConsumerConfig.deadLetterTopic(ConsumedTopics.WORLD_EVENTS, group));
    }

    @Bean
    NewTopic walletEventsDeadLetterTopic() {
        return topic(KafkaConsumerConfig.deadLetterTopic(ConsumedTopics.WALLET_EVENTS, group));
    }

    private NewTopic topic(String name) {
        return TopicBuilder.name(name).partitions(partitions).replicas(replicas).build();
    }
}
