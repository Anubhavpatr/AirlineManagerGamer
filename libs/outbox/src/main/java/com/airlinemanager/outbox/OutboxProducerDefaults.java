package com.airlinemanager.outbox;

import org.apache.kafka.clients.producer.ProducerConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.kafka.DefaultKafkaProducerFactoryCustomizer;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Safe producer settings for the relay (ADR 0018), applied <b>only for keys the service has not
 * set</b>: {@code acks=all}, {@code enable.idempotence=true}, {@code request.timeout.ms} and
 * {@code max.block.ms} no longer than {@code send-timeout}, and {@code delivery.timeout.ms} below
 * {@code lease-duration} (only if Kafka's own rule {@code delivery >= linger + request} still holds).
 */
class OutboxProducerDefaults implements DefaultKafkaProducerFactoryCustomizer {

    private static final Logger log = LoggerFactory.getLogger(OutboxProducerDefaults.class);
    /** Kafka 4 default; the 3.x default is 0. The larger value is the safe one for the check below. */
    private static final long DEFAULT_LINGER_MS = 5;
    private static final long DEFAULT_REQUEST_TIMEOUT_MS = 30_000;

    private final OutboxProperties.Relay relay;

    OutboxProducerDefaults(OutboxProperties properties) {
        this.relay = properties.getRelay();
    }

    @Override
    public void customize(DefaultKafkaProducerFactory<?, ?> factory) {
        Map<String, Object> defaults = defaultsFor(factory.getConfigurationProperties());
        if (!defaults.isEmpty()) {
            factory.updateConfigs(defaults);
        }
    }

    /** The settings to add on top of {@code existing}; never overrides a key that is present. */
    Map<String, Object> defaultsFor(Map<String, Object> existing) {
        Map<String, Object> defaults = new LinkedHashMap<>();
        long sendTimeout = relay.getSendTimeout().toMillis();
        if (!existing.containsKey(ProducerConfig.ACKS_CONFIG)) {
            defaults.put(ProducerConfig.ACKS_CONFIG, "all");
        }
        if (!existing.containsKey(ProducerConfig.ENABLE_IDEMPOTENCE_CONFIG)) {
            defaults.put(ProducerConfig.ENABLE_IDEMPOTENCE_CONFIG, true);
        }
        if (!existing.containsKey(ProducerConfig.REQUEST_TIMEOUT_MS_CONFIG)) {
            defaults.put(ProducerConfig.REQUEST_TIMEOUT_MS_CONFIG, (int) Math.min(DEFAULT_REQUEST_TIMEOUT_MS, sendTimeout));
        }
        if (!existing.containsKey(ProducerConfig.MAX_BLOCK_MS_CONFIG)) {
            defaults.put(ProducerConfig.MAX_BLOCK_MS_CONFIG, sendTimeout);
        }
        if (!existing.containsKey(ProducerConfig.DELIVERY_TIMEOUT_MS_CONFIG)) {
            long delivery = relay.getLeaseDuration().toMillis() - 1000;
            long request = millis(existing.getOrDefault(ProducerConfig.REQUEST_TIMEOUT_MS_CONFIG,
                    defaults.get(ProducerConfig.REQUEST_TIMEOUT_MS_CONFIG)), DEFAULT_REQUEST_TIMEOUT_MS);
            long linger = millis(existing.get(ProducerConfig.LINGER_MS_CONFIG), DEFAULT_LINGER_MS);
            if (delivery >= linger + request) {
                defaults.put(ProducerConfig.DELIVERY_TIMEOUT_MS_CONFIG, (int) delivery);
            } else {
                log.warn("Outbox: not setting delivery.timeout.ms below lease-duration ({} ms): it must be at "
                        + "least linger.ms + request.timeout.ms ({} ms)", delivery, linger + request);
            }
        }
        return defaults;
    }

    private static long millis(Object value, long fallback) {
        if (value == null) {
            return fallback;
        }
        return value instanceof Number n ? n.longValue() : Long.parseLong(value.toString().trim());
    }
}
