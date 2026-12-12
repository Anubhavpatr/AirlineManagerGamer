package com.airlinemanager.outbox;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;

import java.util.function.DoubleSupplier;

/**
 * Micrometer meters, all tagged {@code producer}: counters {@code outbox.claimed},
 * {@code outbox.published}, {@code outbox.failed}, {@code outbox.dead} and the gauge
 * {@code outbox.pending.oldest.age.seconds}. Only loaded when Micrometer is on the classpath.
 */
final class MicrometerOutboxMetrics implements OutboxMetrics {

    private final MeterRegistry registry;
    private final String producer;
    private final Counter claimed;
    private final Counter published;
    private final Counter failed;
    private final Counter dead;

    MicrometerOutboxMetrics(MeterRegistry registry, String producer) {
        this.registry = registry;
        this.producer = producer;
        this.claimed = counter("outbox.claimed", "Outbox rows claimed for sending");
        this.published = counter("outbox.published", "Outbox rows acknowledged by Kafka");
        this.failed = counter("outbox.failed", "Failed outbox send attempts");
        this.dead = counter("outbox.dead", "Outbox rows given up (DEAD)");
    }

    private Counter counter(String name, String description) {
        return Counter.builder(name).description(description).tag("producer", producer).register(registry);
    }

    @Override
    public void claimed(int count) {
        claimed.increment(count);
    }

    @Override
    public void published() {
        published.increment();
    }

    @Override
    public void failed() {
        failed.increment();
    }

    @Override
    public void dead() {
        dead.increment();
    }

    @Override
    public void oldestPendingAge(DoubleSupplier ageSeconds) {
        Gauge.builder("outbox.pending.oldest.age.seconds", ageSeconds, DoubleSupplier::getAsDouble)
                .description("Age of the oldest PENDING outbox row (0 when there is none)")
                .tag("producer", producer)
                .strongReference(true)
                .register(registry);
    }
}
