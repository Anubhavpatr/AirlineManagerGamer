package com.airlinemanager.outbox;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.kafka.KafkaAutoConfiguration;
import org.springframework.boot.autoconfigure.orm.jpa.HibernateJpaAutoConfiguration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.core.env.Environment;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;

@AutoConfiguration(after = {HibernateJpaAutoConfiguration.class, KafkaAutoConfiguration.class})
@ConditionalOnBean(EntityManagerFactory.class)
@EnableConfigurationProperties(OutboxProperties.class)
public class OutboxAutoConfiguration {

    /** Our own mapper, so a service's Jackson customisations cannot change the wire format. */
    public static ObjectMapper outboxObjectMapper() {
        return new ObjectMapper()
                .registerModule(new JavaTimeModule())
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
    }

    @Bean
    @ConditionalOnMissingBean
    public OutboxWriter outboxWriter(EntityManager entityManager) {
        return new OutboxWriter(entityManager, outboxObjectMapper());
    }

    @Bean
    @ConditionalOnMissingBean
    public ProcessedEventStore processedEventStore(EntityManager entityManager) {
        return new ProcessedEventStore(entityManager);
    }

    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnBean({KafkaTemplate.class, PlatformTransactionManager.class})
    public OutboxRelay outboxRelay(EntityManager entityManager,
                                   PlatformTransactionManager transactionManager,
                                   ObjectProvider<KafkaTemplate<String, String>> kafkaTemplate,
                                   OutboxProperties properties,
                                   Environment environment) {
        String producer = properties.getProducer() != null
                ? properties.getProducer()
                : environment.getRequiredProperty("spring.application.name");
        return new OutboxRelay(entityManager, new TransactionTemplate(transactionManager),
                kafkaTemplate.getObject(), outboxObjectMapper(), properties, producer, Clock.systemUTC());
    }

    @Bean
    @ConditionalOnBean(OutboxRelay.class)
    @ConditionalOnProperty(prefix = "outbox.relay", name = "enabled", havingValue = "true", matchIfMissing = true)
    public OutboxRelayScheduler outboxRelayScheduler(OutboxRelay relay, OutboxProperties properties) {
        return new OutboxRelayScheduler(relay, properties);
    }
}
