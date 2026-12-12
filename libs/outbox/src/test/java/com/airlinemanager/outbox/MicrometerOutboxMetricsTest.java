package com.airlinemanager.outbox;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class MicrometerOutboxMetricsTest {

    @Test
    void countersAndGaugeAreTaggedWithTheProducer() {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        MicrometerOutboxMetrics metrics = new MicrometerOutboxMetrics(registry, "auth-service");

        metrics.claimed(3);
        metrics.published();
        metrics.failed();
        metrics.failed();
        metrics.dead();
        metrics.oldestPendingAge(() -> 12.5);

        assertThat(registry.get("outbox.claimed").tag("producer", "auth-service").counter().count()).isEqualTo(3);
        assertThat(registry.get("outbox.published").tag("producer", "auth-service").counter().count()).isEqualTo(1);
        assertThat(registry.get("outbox.failed").tag("producer", "auth-service").counter().count()).isEqualTo(2);
        assertThat(registry.get("outbox.dead").tag("producer", "auth-service").counter().count()).isEqualTo(1);
        assertThat(registry.get("outbox.pending.oldest.age.seconds").tag("producer", "auth-service").gauge().value())
                .isEqualTo(12.5);
    }
}
