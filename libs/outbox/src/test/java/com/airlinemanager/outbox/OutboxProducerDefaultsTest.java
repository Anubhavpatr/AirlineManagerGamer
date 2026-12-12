package com.airlinemanager.outbox;

import org.apache.kafka.clients.producer.ProducerConfig;
import org.junit.jupiter.api.Test;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class OutboxProducerDefaultsTest {

    final OutboxProducerDefaults defaults = new OutboxProducerDefaults(new OutboxProperties());

    @Test
    void addsSafeSettingsWhenTheServiceSetNone() {
        assertThat(defaults.defaultsFor(Map.of())).containsExactlyInAnyOrderEntriesOf(Map.of(
                ProducerConfig.ACKS_CONFIG, "all",
                ProducerConfig.ENABLE_IDEMPOTENCE_CONFIG, true,
                ProducerConfig.REQUEST_TIMEOUT_MS_CONFIG, 10_000,
                ProducerConfig.MAX_BLOCK_MS_CONFIG, 10_000L,
                ProducerConfig.DELIVERY_TIMEOUT_MS_CONFIG, 29_000)); // below the 30 s lease
    }

    @Test
    void neverOverridesWhatTheServiceSet() {
        // What every service's application.yml sets today.
        Map<String, Object> service = Map.of(
                ProducerConfig.ACKS_CONFIG, "1",
                ProducerConfig.ENABLE_IDEMPOTENCE_CONFIG, "false",
                ProducerConfig.REQUEST_TIMEOUT_MS_CONFIG, "10000",
                ProducerConfig.DELIVERY_TIMEOUT_MS_CONFIG, "30000");
        assertThat(defaults.defaultsFor(service)).containsOnlyKeys(ProducerConfig.MAX_BLOCK_MS_CONFIG);
    }

    @Test
    void skipsDeliveryTimeoutWhenKafkaWouldRejectIt() {
        Map<String, Object> service = Map.of(ProducerConfig.REQUEST_TIMEOUT_MS_CONFIG, 60_000);
        assertThat(defaults.defaultsFor(service)).doesNotContainKey(ProducerConfig.DELIVERY_TIMEOUT_MS_CONFIG);
    }

    @Test
    void customisesAProducerFactory() {
        DefaultKafkaProducerFactory<String, String> factory = new DefaultKafkaProducerFactory<>(
                Map.of(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, "localhost:9092", ProducerConfig.ACKS_CONFIG, "1"));
        defaults.customize(factory);
        assertThat(factory.getConfigurationProperties())
                .containsEntry(ProducerConfig.ACKS_CONFIG, "1")
                .containsEntry(ProducerConfig.ENABLE_IDEMPOTENCE_CONFIG, true)
                .containsEntry(ProducerConfig.DELIVERY_TIMEOUT_MS_CONFIG, 29_000);
    }
}
