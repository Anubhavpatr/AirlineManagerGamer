package com.airlinemanager.progression.config;

import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.progression.adapter.in.messaging.UnprocessableEventException;
import com.fasterxml.jackson.core.JsonProcessingException;
import org.apache.kafka.common.TopicPartition;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.CommonErrorHandler;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.kafka.support.serializer.DeserializationException;
import org.springframework.util.backoff.ExponentialBackOff;

/**
 * Consumer error handling (ARCHITECTURE.md section 7): exponential backoff 1 s → 30 s, 5 attempts
 * in total, then the record goes to {@code <topic>.<consumer-group>.dlt}. Records that can never
 * succeed (malformed JSON, unknown version, invalid values) go to the DLT at once.
 * Spring Boot applies this {@link CommonErrorHandler} bean to the default listener container.
 */
@Configuration
class KafkaConsumerConfig {

    static String deadLetterTopic(String topic, String consumerGroup) {
        return topic + "." + consumerGroup + ".dlt";
    }

    @Bean
    CommonErrorHandler kafkaErrorHandler(KafkaTemplate<String, String> kafkaTemplate,
                                         @Value("${spring.kafka.consumer.group-id}") String group,
                                         @Value("${app.kafka.consumer.backoff-initial:1s}") java.time.Duration initial,
                                         @Value("${app.kafka.consumer.backoff-max:30s}") java.time.Duration max) {
        DeadLetterPublishingRecoverer recoverer = new DeadLetterPublishingRecoverer(kafkaTemplate,
                (record, ex) -> new TopicPartition(deadLetterTopic(record.topic(), group), record.partition()));

        ExponentialBackOff backOff = new ExponentialBackOff(initial.toMillis(), 2.0);
        backOff.setMaxInterval(max.toMillis());
        backOff.setMaxAttempts(4); // 1 delivery + 4 retries = 5 attempts

        DefaultErrorHandler handler = new DefaultErrorHandler(recoverer, backOff);
        handler.addNotRetryableExceptions(
                DeserializationException.class,
                JsonProcessingException.class,
                UnprocessableEventException.class,
                InvariantViolationException.class);
        return handler;
    }
}
