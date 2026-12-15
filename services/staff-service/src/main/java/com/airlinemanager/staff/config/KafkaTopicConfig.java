package com.airlinemanager.staff.config;

import com.airlinemanager.staff.adapter.in.messaging.ConsumedTopics;
import com.airlinemanager.staff.adapter.out.messaging.StaffTopics;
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
    NewTopic workforceEventsTopic() {
        return topic(StaffTopics.WORKFORCE_EVENTS);
    }

    /** Dead-letter topics of the consumed topics; same partition count, so dead letters keep their partition. */
    @Bean
    KafkaAdmin.NewTopics deadLetterTopics(@Value("${spring.kafka.consumer.group-id}") String group) {
        return new KafkaAdmin.NewTopics(
                topic(KafkaConsumerConfig.deadLetterTopic(ConsumedTopics.HUB_EVENTS, group)),
                topic(KafkaConsumerConfig.deadLetterTopic(ConsumedTopics.ROUTE_EVENTS, group)),
                topic(KafkaConsumerConfig.deadLetterTopic(ConsumedTopics.AIRCRAFT_EVENTS, group)),
                topic(KafkaConsumerConfig.deadLetterTopic(ConsumedTopics.WORLD_EVENTS, group)),
                topic(KafkaConsumerConfig.deadLetterTopic(ConsumedTopics.WALLET_EVENTS, group)),
                topic(KafkaConsumerConfig.deadLetterTopic(ConsumedTopics.RESEARCH_EVENTS, group)));
    }

    private NewTopic topic(String name) {
        return TopicBuilder.name(name).partitions(partitions).replicas(replicas).build();
    }
}
