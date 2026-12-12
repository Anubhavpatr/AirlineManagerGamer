package com.airlinemanager.outbox;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.kafka.KafkaAutoConfiguration;
import org.springframework.boot.autoconfigure.orm.jpa.HibernateJpaAutoConfiguration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.transaction.PlatformTransactionManager;

import java.time.Clock;
import java.util.Random;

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

    static String producerName(OutboxProperties properties, Environment environment) {
        return properties.getProducer() != null
                ? properties.getProducer()
                : environment.getRequiredProperty("spring.application.name");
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

    /** acks=all, idempotence and bounded timeouts, only where the service set nothing (ADR 0018). */
    @Bean
    @ConditionalOnClass(name = "org.springframework.boot.autoconfigure.kafka.DefaultKafkaProducerFactoryCustomizer")
    public OutboxProducerDefaults outboxProducerDefaults(OutboxProperties properties) {
        return new OutboxProducerDefaults(properties);
    }

    @Bean(destroyMethod = "close")
    @ConditionalOnMissingBean
    @ConditionalOnBean({KafkaTemplate.class, PlatformTransactionManager.class})
    public OutboxRelay outboxRelay(EntityManager entityManager,
                                   PlatformTransactionManager transactionManager,
                                   ObjectProvider<KafkaTemplate<String, String>> kafkaTemplate,
                                   ObjectProvider<OutboxMetrics> metrics,
                                   OutboxProperties properties,
                                   Environment environment) {
        return new OutboxRelay(new JpaOutboxStore(entityManager, transactionManager),
                kafkaTemplate.getObject(), outboxObjectMapper(), properties,
                producerName(properties, environment), Clock.systemUTC(), new Random(),
                metrics.getIfAvailable(() -> OutboxMetrics.NOOP));
    }

    @Bean
    @ConditionalOnBean(OutboxRelay.class)
    @ConditionalOnProperty(prefix = "outbox.relay", name = "enabled", havingValue = "true", matchIfMissing = true)
    public OutboxRelayScheduler outboxRelayScheduler(OutboxRelay relay, OutboxProperties properties) {
        return new OutboxRelayScheduler(relay, properties, new Random());
    }

    /** Micrometer meters, only when Micrometer is present and a single MeterRegistry bean exists. */
    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(name = "io.micrometer.core.instrument.MeterRegistry")
    static class OutboxMetricsConfiguration {

        @Bean
        @ConditionalOnMissingBean
        OutboxMetrics outboxMetrics(ObjectProvider<MeterRegistry> registry, OutboxProperties properties,
                                    Environment environment) {
            MeterRegistry meterRegistry = registry.getIfUnique();
            return meterRegistry == null
                    ? OutboxMetrics.NOOP
                    : new MicrometerOutboxMetrics(meterRegistry, producerName(properties, environment));
        }
    }
}
