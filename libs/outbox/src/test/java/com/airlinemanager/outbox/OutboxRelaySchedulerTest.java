package com.airlinemanager.outbox;

import com.airlinemanager.outbox.RelayFakes.CountingMetrics;
import com.airlinemanager.outbox.RelayFakes.FakeKafka;
import com.airlinemanager.outbox.RelayFakes.FakeStore;
import com.airlinemanager.outbox.RelayFakes.FixedRandom;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.kafka.support.SendResult;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Random;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

class OutboxRelaySchedulerTest {

    final FakeStore store = new FakeStore();
    final FakeKafka kafka = new FakeKafka(store);
    final OutboxProperties properties = new OutboxProperties();
    OutboxRelay relay;
    OutboxRelayScheduler scheduler;

    @AfterEach
    void tearDown() {
        if (scheduler != null) {
            scheduler.stop();
        }
        if (relay != null) {
            relay.close();
        }
    }

    OutboxRelayScheduler scheduler() {
        relay = new OutboxRelay(store, kafka, OutboxAutoConfiguration.outboxObjectMapper(), properties,
                "test-service", Clock.systemUTC(), new Random(), new CountingMetrics());
        scheduler = new OutboxRelayScheduler(relay, properties, new Random());
        return scheduler;
    }

    static void waitUntil(java.util.function.BooleanSupplier condition) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (!condition.getAsBoolean()) {
            assertThat(System.nanoTime() < deadline).as("condition reached within 5 s").isTrue();
            Thread.sleep(5);
        }
    }

    @Test
    void sleepIsThePollIntervalTimesOneToOneAndAHalf() {
        properties.getRelay().setPollInterval(Duration.ofMillis(1000));
        relay = new OutboxRelay(store, kafka, OutboxAutoConfiguration.outboxObjectMapper(), properties,
                "test-service", Clock.systemUTC(), new Random(), new CountingMetrics());
        assertThat(new OutboxRelayScheduler(relay, properties, new FixedRandom(false)).sleepMillis()).isEqualTo(1000);
        assertThat(new OutboxRelayScheduler(relay, properties, new FixedRandom(true)).sleepMillis()).isBetween(1499L, 1500L);
        OutboxRelayScheduler random = new OutboxRelayScheduler(relay, properties, new Random(7));
        for (int i = 0; i < 1000; i++) {
            assertThat(random.sleepMillis()).isBetween(1000L, 1500L);
        }
    }

    @Test
    void aPublishedRowWakesTheNextTickWithoutWaitingForThePollInterval() throws Exception {
        properties.getRelay().setPollInterval(Duration.ofSeconds(30));
        Instant now = Instant.now();
        store.add("a", now.minusSeconds(2));
        store.add("a", now.minusSeconds(1)); // held back until the first is published

        scheduler().start();
        assertThat(scheduler.isRunning()).isTrue();

        waitUntil(() -> store.rows.values().stream().allMatch(r -> r.status == OutboxStatus.PUBLISHED));
        assertThat(kafka.sent).hasSize(2);
    }

    @Test
    void stopWaitsForCallbacksInFlight() throws Exception {
        properties.getRelay().setPollInterval(Duration.ofSeconds(30));
        CompletableFuture<SendResult<String, String>> slow = new CompletableFuture<>();
        kafka.behaviour = record -> {
            CompletableFuture.delayedExecutor(300, TimeUnit.MILLISECONDS).execute(() -> slow.complete(null));
            return slow;
        };
        store.add("a", Instant.now().minusSeconds(1));

        scheduler().start();
        waitUntil(() -> !kafka.sent.isEmpty());
        scheduler.stop();

        assertThat(scheduler.isRunning()).isFalse();
        assertThat(relay.inFlight()).isZero();
        assertThat(store.only().status).isEqualTo(OutboxStatus.PUBLISHED);
    }

    @Test
    void aFailingTickDoesNotKillTheLoop() throws Exception {
        properties.getRelay().setPollInterval(Duration.ofMillis(10));
        FakeStore failing = new FakeStore() {
            @Override
            public java.util.List<DeadEvent> reapExhausted(Instant now, int maxAttempts) {
                if (claims.incrementAndGet() < 3) {
                    throw new IllegalStateException("database down");
                }
                return java.util.List.of();
            }
        };
        relay = new OutboxRelay(failing, kafka, OutboxAutoConfiguration.outboxObjectMapper(), properties,
                "test-service", Clock.systemUTC(), new Random(), new CountingMetrics());
        scheduler = new OutboxRelayScheduler(relay, properties, new Random());
        scheduler.start();

        waitUntil(() -> failing.claims.get() >= 5);
    }
}
