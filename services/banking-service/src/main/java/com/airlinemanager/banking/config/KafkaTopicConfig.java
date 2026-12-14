package com.airlinemanager.banking.config;

import com.airlinemanager.banking.adapter.in.messaging.ConsumedTopics;
import com.airlinemanager.banking.adapter.out.messaging.BankingTopics;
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
    NewTopic loanEventsTopic() {
        return topic(BankingTopics.LOAN_EVENTS);
    }

    /**
     * Owned by wallet-service (ADR 0006), declared here too with the same settings: the outbox relay holds
     * back this service's rows until the topic exists. Declaring an existing topic is a no-op.
     */
    @Bean
    NewTopic walletCommandsTopic() {
        return topic(BankingTopics.WALLET_COMMANDS);
    }

    /** Dead-letter topics of the four consumed topics; same partition count, so dead letters keep their partition. */
    @Bean
    KafkaAdmin.NewTopics deadLetterTopics(@Value("${spring.kafka.consumer.group-id}") String group) {
        return new KafkaAdmin.NewTopics(
                topic(KafkaConsumerConfig.deadLetterTopic(ConsumedTopics.WALLET_EVENTS, group)),
                topic(KafkaConsumerConfig.deadLetterTopic(ConsumedTopics.RESEARCH_EVENTS, group)),
                topic(KafkaConsumerConfig.deadLetterTopic(ConsumedTopics.WORLD_EVENTS, group)),
                topic(KafkaConsumerConfig.deadLetterTopic(ConsumedTopics.OPERATIONS_RESULT_EVENTS, group)));
    }

    private NewTopic topic(String name) {
        return TopicBuilder.name(name).partitions(partitions).replicas(replicas).build();
    }
}
