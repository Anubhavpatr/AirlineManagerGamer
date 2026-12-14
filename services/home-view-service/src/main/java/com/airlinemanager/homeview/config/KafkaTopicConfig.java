package com.airlinemanager.homeview.config;

import com.airlinemanager.homeview.adapter.in.messaging.FleetEvents;
import com.airlinemanager.homeview.adapter.in.messaging.NetworkEvents;
import com.airlinemanager.homeview.adapter.in.messaging.OperationsEvents;
import com.airlinemanager.homeview.adapter.in.messaging.ProgressionEvents;
import com.airlinemanager.homeview.adapter.in.messaging.SourceEvents;
import com.airlinemanager.homeview.adapter.in.messaging.WorldEvents;
import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

/** Dead-letter topics of this consumer (dev). This service publishes no topic of its own. */
@Configuration
class KafkaTopicConfig {

    @Value("${app.kafka.topics.partitions:3}")
    int partitions;

    @Value("${app.kafka.topics.replicas:1}")
    short replicas;

    @Value("${spring.kafka.consumer.group-id}")
    String group;

    @Bean
    NewTopic playerEventsDeadLetterTopic() {
        return dlt(SourceEvents.PLAYER_TOPIC);
    }

    @Bean
    NewTopic walletEventsDeadLetterTopic() {
        return dlt(SourceEvents.WALLET_TOPIC);
    }

    @Bean
    NewTopic worldEventsDeadLetterTopic() {
        return dlt(WorldEvents.WORLD_TOPIC);
    }

    @Bean
    NewTopic routeEventsDeadLetterTopic() {
        return dlt(NetworkEvents.ROUTE_TOPIC);
    }

    @Bean
    NewTopic fleetEventsDeadLetterTopic() {
        return dlt(FleetEvents.AIRCRAFT_TOPIC);
    }

    @Bean
    NewTopic hubEventsDeadLetterTopic() {
        return dlt(NetworkEvents.HUB_TOPIC);
    }

    /** ADR 0023. The source topic itself is declared by operations-service, its producer. */
    @Bean
    NewTopic operationsResultEventsDeadLetterTopic() {
        return dlt(OperationsEvents.RESULT_TOPIC);
    }

    /** ADR 0031. The source topic itself is declared by progression-service, its producer. */
    @Bean
    NewTopic progressionStandingEventsDeadLetterTopic() {
        return dlt(ProgressionEvents.STANDING_TOPIC);
    }

    private NewTopic dlt(String source) {
        return TopicBuilder.name(KafkaConsumerConfig.deadLetterTopic(source, group))
                .partitions(partitions).replicas(replicas).build();
    }
}
