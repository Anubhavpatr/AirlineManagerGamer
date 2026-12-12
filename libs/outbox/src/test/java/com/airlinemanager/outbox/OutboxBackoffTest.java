package com.airlinemanager.outbox;

import com.airlinemanager.outbox.RelayFakes.FixedRandom;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.Random;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OutboxBackoffTest {

    final OutboxBackoff defaults = OutboxBackoff.of(new OutboxProperties().getRelay()); // 2 s × 2^(n-1), max 5 min

    @Test
    void capGrowsExponentiallyFromTheInitialDelay() {
        assertThat(defaults.cap(1)).isEqualTo(Duration.ofSeconds(2));
        assertThat(defaults.cap(2)).isEqualTo(Duration.ofSeconds(4));
        assertThat(defaults.cap(3)).isEqualTo(Duration.ofSeconds(8));
        assertThat(defaults.cap(8)).isEqualTo(Duration.ofSeconds(256));
    }

    @Test
    void capIsMonotonicAndNeverExceedsTheMaximum() {
        Duration previous = Duration.ZERO;
        for (int attempt = 1; attempt <= 2000; attempt++) {
            Duration cap = defaults.cap(attempt);
            assertThat(cap).isGreaterThanOrEqualTo(previous).isLessThanOrEqualTo(Duration.ofMinutes(5));
            previous = cap;
        }
        assertThat(defaults.cap(9)).isEqualTo(Duration.ofMinutes(5)); // 512 s capped at 300 s
        assertThat(defaults.cap(Integer.MAX_VALUE)).isEqualTo(Duration.ofMinutes(5)); // no overflow
    }

    @Test
    void equalJitterStaysWithinHalfTheCapAndTheCap() {
        Random random = new Random(42);
        for (int attempt = 1; attempt <= 12; attempt++) {
            Duration cap = defaults.cap(attempt);
            for (int i = 0; i < 500; i++) {
                Duration delay = defaults.delay(attempt, random);
                assertThat(delay).isBetween(cap.dividedBy(2), cap);
            }
        }
    }

    @Test
    void jitterBoundsAreReachedExactly() {
        OutboxBackoff odd = new OutboxBackoff(Duration.ofMillis(1001), 1.0, Duration.ofMillis(1001));
        assertThat(odd.delay(1, new FixedRandom(false))).isEqualTo(Duration.ofMillis(500));
        assertThat(odd.delay(1, new FixedRandom(true))).isEqualTo(Duration.ofMillis(1001));
    }

    @Test
    void invalidSettingsAreRejected() {
        assertThatThrownBy(() -> new OutboxBackoff(Duration.ZERO, 2.0, Duration.ofSeconds(1)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new OutboxBackoff(Duration.ofSeconds(1), 0.5, Duration.ofSeconds(1)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new OutboxBackoff(Duration.ofSeconds(2), 2.0, Duration.ofSeconds(1)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> defaults.cap(0)).isInstanceOf(IllegalArgumentException.class);
    }
}
