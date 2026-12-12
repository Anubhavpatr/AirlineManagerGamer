package com.airlinemanager.outbox;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;

import java.time.Duration;
import java.util.Map;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OutboxPropertiesTest {

    @Test
    void defaultsMatchTheBrief() {
        OutboxProperties.Relay relay = new OutboxProperties().getRelay();
        assertThat(relay.isEnabled()).isTrue();
        assertThat(relay.getPollInterval()).isEqualTo(Duration.ofMillis(500));
        assertThat(relay.getBatchSize()).isEqualTo(100);
        assertThat(relay.getSendTimeout()).isEqualTo(Duration.ofSeconds(10));
        assertThat(relay.getLeaseDuration()).isEqualTo(Duration.ofSeconds(30));
        assertThat(relay.getMaxAttempts()).isEqualTo(10);
        assertThat(relay.getBackoffInitial()).isEqualTo(Duration.ofSeconds(2));
        assertThat(relay.getBackoffMultiplier()).isEqualTo(2.0);
        assertThat(relay.getBackoffMax()).isEqualTo(Duration.ofMinutes(5));
        assertThat(relay.getCallbackThreads()).isEqualTo(4);
        assertThat(relay.getRetention()).isEqualTo(Duration.ofDays(7));
        assertThat(relay.getCleanupInterval()).isEqualTo(Duration.ofHours(1));
        assertThatCode(new OutboxProperties()::validate).doesNotThrowAnyException();
    }

    @Test
    void bindsExistingAndNewKebabCaseNames() {
        OutboxProperties bound = new Binder(new MapConfigurationPropertySource(Map.of(
                "outbox.producer", "p",
                "outbox.relay.enabled", "false",
                "outbox.relay.poll-interval", "100ms",
                "outbox.relay.send-timeout", "2s",
                "outbox.relay.lease-duration", "5s",
                "outbox.relay.max-attempts", "3",
                "outbox.relay.backoff-initial", "1s",
                "outbox.relay.backoff-multiplier", "3",
                "outbox.relay.backoff-max", "1m",
                "outbox.relay.callback-threads", "2")))
                .bind("outbox", OutboxProperties.class).get();
        assertThat(bound.getProducer()).isEqualTo("p");
        assertThat(bound.getRelay().isEnabled()).isFalse();
        assertThat(bound.getRelay().getPollInterval()).isEqualTo(Duration.ofMillis(100));
        assertThat(bound.getRelay().getLeaseDuration()).isEqualTo(Duration.ofSeconds(5));
        assertThat(bound.getRelay().getMaxAttempts()).isEqualTo(3);
        assertThat(bound.getRelay().getBackoffMultiplier()).isEqualTo(3.0);
        assertThat(bound.getRelay().getBackoffMax()).isEqualTo(Duration.ofMinutes(1));
        assertThat(bound.getRelay().getCallbackThreads()).isEqualTo(2);
    }

    static void assertInvalid(Consumer<OutboxProperties.Relay> change, String message) {
        OutboxProperties properties = new OutboxProperties();
        change.accept(properties.getRelay());
        assertThatThrownBy(properties::validate)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(message);
    }

    @Test
    void leaseMustBeLargerThanTheSendTimeout() {
        assertInvalid(r -> r.setLeaseDuration(Duration.ofSeconds(10)), "lease-duration");
        assertInvalid(r -> r.setSendTimeout(Duration.ofSeconds(31)), "lease-duration");
    }

    @Test
    void attemptsAndBackoffMustBeSensible() {
        assertInvalid(r -> r.setMaxAttempts(0), "max-attempts");
        assertInvalid(r -> r.setBackoffInitial(Duration.ZERO), "backoff-initial");
        assertInvalid(r -> r.setBackoffInitial(Duration.ofSeconds(-1)), "backoff-initial");
        assertInvalid(r -> r.setBackoffMax(Duration.ofSeconds(1)), "backoff-max");
        assertInvalid(r -> r.setBackoffMultiplier(0), "backoff-multiplier");
        assertInvalid(r -> r.setBackoffMultiplier(Double.NaN), "backoff-multiplier");
        assertInvalid(r -> r.setBatchSize(0), "batch-size");
        assertInvalid(r -> r.setCallbackThreads(0), "callback-threads");
        assertInvalid(r -> r.setPollInterval(Duration.ZERO), "poll-interval");
    }
}
