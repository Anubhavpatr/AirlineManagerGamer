package com.airlinemanager.outbox;

import com.airlinemanager.outbox.OutboxStore.DeadEvent;
import com.airlinemanager.outbox.RelayFakes.CountingMetrics;
import com.airlinemanager.outbox.RelayFakes.FakeKafka;
import com.airlinemanager.outbox.RelayFakes.FakeStore;
import com.airlinemanager.outbox.RelayFakes.FixedRandom;
import com.airlinemanager.outbox.RelayFakes.Row;
import com.airlinemanager.outbox.RelayFakes.StepClock;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.kafka.support.SendResult;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.random.RandomGenerator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OutboxRelayTest {

    static final Instant T0 = Instant.parse("2026-12-12T10:00:00Z");
    static final ObjectMapper MAPPER = OutboxAutoConfiguration.outboxObjectMapper();

    final FakeStore store = new FakeStore();
    final FakeKafka kafka = new FakeKafka(store);
    final CountingMetrics metrics = new CountingMetrics();
    final OutboxProperties properties = new OutboxProperties();
    final AtomicInteger wakes = new AtomicInteger();
    ExecutorService callbacks;

    @BeforeEach
    void setUp() {
        AtomicInteger n = new AtomicInteger();
        callbacks = Executors.newFixedThreadPool(2, r -> new Thread(r, "test-callback-" + n.incrementAndGet()));
    }

    @AfterEach
    void tearDown() {
        callbacks.shutdownNow();
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            TransactionSynchronizationManager.setActualTransactionActive(false);
        }
    }

    OutboxRelay relay(Clock clock, RandomGenerator random) {
        OutboxRelay relay = new OutboxRelay(store, kafka, MAPPER, properties, "test-service", clock, random,
                callbacks, metrics);
        relay.onPublished(wakes::incrementAndGet);
        return relay;
    }

    OutboxRelay relay() {
        return relay(Clock.fixed(T0, ZoneOffset.UTC), new FixedRandom(false));
    }

    static String header(ProducerRecord<String, String> record, String name) {
        return new String(record.headers().lastHeader(name).value(), StandardCharsets.UTF_8);
    }

    @Test
    void successPublishesTheRowAndWakesTheScheduler() throws Exception {
        Row row = store.add("agg-1", T0.minusSeconds(1));
        OutboxRelay relay = relay();

        assertThat(relay.relayOnce()).isEqualTo(1);
        assertThat(relay.awaitIdle(Duration.ofSeconds(5))).isTrue();

        assertThat(row.status).isEqualTo(OutboxStatus.PUBLISHED);
        assertThat(row.publishedAt).isEqualTo(T0);
        assertThat(row.lockToken).isNull();
        assertThat(row.lockedUntil).isNull();
        assertThat(row.attempts).isEqualTo(1);
        assertThat(metrics.claimed).hasValue(1);
        assertThat(metrics.published).hasValue(1);
        assertThat(wakes).hasValue(1);

        ProducerRecord<String, String> record = kafka.sent.get(0);
        assertThat(record.topic()).isEqualTo("test.topic");
        assertThat(record.key()).isEqualTo("agg-1");
        assertThat(header(record, EventHeaders.EVENT_ID)).isEqualTo(row.id.toString());
        assertThat(header(record, EventHeaders.EVENT_TYPE)).isEqualTo("test.ThingHappened");
        assertThat(header(record, EventHeaders.EVENT_VERSION)).isEqualTo("1");
        EventEnvelope envelope = MAPPER.readValue(record.value(), EventEnvelope.class);
        assertThat(envelope.eventId()).isEqualTo(row.id);
        assertThat(envelope.producer()).isEqualTo("test-service");
        assertThat(envelope.payload().get("name").asText()).isEqualTo("n");
    }

    @Test
    void failureSchedulesTheNextAttemptWithBackoffAndJitter() {
        kafka.behaviour = record -> CompletableFuture.failedFuture(new IllegalStateException("broker down"));
        Row shortest = store.add("a", T0.minusSeconds(2));
        OutboxRelay minJitter = relay(Clock.fixed(T0, ZoneOffset.UTC), new FixedRandom(false));
        minJitter.relayOnce();
        minJitter.awaitIdle(Duration.ofSeconds(5));

        // attempt 1: d = backoff-initial = 2 s; equal jitter → [1 s, 2 s]
        assertThat(shortest.status).isEqualTo(OutboxStatus.PENDING);
        assertThat(shortest.attempts).isEqualTo(1);
        assertThat(shortest.nextAttemptAt).isEqualTo(T0.plusSeconds(1));
        assertThat(shortest.lastError).isEqualTo("IllegalStateException: broker down");
        assertThat(shortest.lockToken).isNull();
        assertThat(shortest.lockedUntil).isNull();
        assertThat(metrics.failed).hasValue(1);
        assertThat(wakes).hasValue(0);

        Row longest = store.add("b", T0.minusSeconds(1));
        longest.attempts = 2; // this claim is attempt 3: d = 2 s × 2² = 8 s
        OutboxRelay maxJitter = relay(Clock.fixed(T0, ZoneOffset.UTC), new FixedRandom(true));
        maxJitter.relayOnce();
        maxJitter.awaitIdle(Duration.ofSeconds(5));

        assertThat(longest.attempts).isEqualTo(3);
        assertThat(longest.nextAttemptAt).isEqualTo(T0.plusSeconds(8));
        assertThat(shortest.attempts).as("not due yet").isEqualTo(1);
    }

    @Test
    void theAttemptThatReachesMaxAttemptsMakesTheRowDead() {
        properties.getRelay().setMaxAttempts(3);
        kafka.behaviour = record -> CompletableFuture.failedFuture(new IllegalStateException("broker down"));
        Row row = store.add("a", T0.minusSeconds(1));
        row.attempts = 2;
        OutboxRelay relay = relay();

        relay.relayOnce();
        relay.awaitIdle(Duration.ofSeconds(5));

        assertThat(row.status).isEqualTo(OutboxStatus.DEAD);
        assertThat(row.attempts).isEqualTo(3);
        assertThat(row.deadAt).isEqualTo(T0);
        assertThat(row.lastError).contains("broker down");
        assertThat(row.lockToken).isNull();
        assertThat(metrics.failed).hasValue(1);
        assertThat(metrics.dead).hasValue(1);

        // A DEAD row is never claimed again, and no longer holds back its aggregate.
        Row next = store.add("a", T0);
        kafka.behaviour = record -> CompletableFuture.completedFuture(null);
        assertThat(relay.relayOnce()).isEqualTo(1);
        relay.awaitIdle(Duration.ofSeconds(5));
        assertThat(next.status).isEqualTo(OutboxStatus.PUBLISHED);
        assertThat(row.status).isEqualTo(OutboxStatus.DEAD);
    }

    @Test
    void aLateCallbackWithAnotherReplicasTokenChangesNothing() {
        CompletableFuture<SendResult<String, String>> pending = new CompletableFuture<>();
        kafka.behaviour = record -> pending;
        Row row = store.add("a", T0.minusSeconds(1));
        OutboxRelay relay = relay();
        relay.relayOnce();

        // Our lease expired; another replica claimed the row with its own token.
        UUID otherReplica = UUID.randomUUID();
        row.lockToken = otherReplica;
        row.attempts = 2;
        pending.complete(null);
        relay.awaitIdle(Duration.ofSeconds(5));

        assertThat(row.status).isEqualTo(OutboxStatus.PENDING);
        assertThat(row.lockToken).isEqualTo(otherReplica);
        assertThat(row.publishedAt).isNull();
        assertThat(metrics.published).hasValue(0);
        assertThat(wakes).hasValue(0);
        assertThat(relay.inFlight()).isZero();
    }

    @Test
    void aLateFailureCallbackAfterLosingTheLeaseChangesNothing() {
        CompletableFuture<SendResult<String, String>> pending = new CompletableFuture<>();
        kafka.behaviour = record -> pending;
        properties.getRelay().setMaxAttempts(1);
        Row row = store.add("a", T0.minusSeconds(1));
        OutboxRelay relay = relay();
        relay.relayOnce();

        row.lockToken = UUID.randomUUID();
        pending.completeExceptionally(new IllegalStateException("late"));
        relay.awaitIdle(Duration.ofSeconds(5));

        assertThat(row.status).isEqualTo(OutboxStatus.PENDING);
        assertThat(row.lastError).isNull();
        assertThat(metrics.dead).hasValue(0);
    }

    @Test
    void theCallbackRunsOnTheCallbackExecutorNotOnTheThreadThatCompletedTheSend() throws Exception {
        CompletableFuture<SendResult<String, String>> pending = new CompletableFuture<>();
        kafka.behaviour = record -> pending;
        store.add("a", T0.minusSeconds(1));
        OutboxRelay relay = relay();
        relay.relayOnce();

        Thread producerIo = new Thread(() -> pending.complete(null), "kafka-producer-network-thread | fake");
        producerIo.start();
        producerIo.join();
        relay.awaitIdle(Duration.ofSeconds(5));

        assertThat(store.callbackThreads).hasSize(1);
        assertThat(store.callbackThreads.get(0)).startsWith("test-callback-");
    }

    @Test
    void sendsHappenWithNoTransactionAndOutsideEveryStoreCall() {
        for (int i = 0; i < 20; i++) {
            store.add("agg-" + i, T0.minusSeconds(20 - i));
        }
        OutboxRelay relay = relay();

        assertThat(relay.relayOnce()).isEqualTo(20);
        relay.awaitIdle(Duration.ofSeconds(5));

        assertThat(kafka.sent).hasSize(20);
        assertThat(kafka.violations).isEmpty();
        assertThat(metrics.published).hasValue(20);
    }

    @Test
    void refusesToRunInsideATransaction() {
        store.add("a", T0.minusSeconds(1));
        OutboxRelay relay = relay();

        TransactionSynchronizationManager.setActualTransactionActive(true);
        assertThatThrownBy(relay::relayOnce)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("inside a database transaction");
        assertThatThrownBy(relay::cleanupBatch).isInstanceOf(IllegalStateException.class);
        TransactionSynchronizationManager.setActualTransactionActive(false);

        assertThat(store.claims).hasValue(0);
        assertThat(kafka.sent).isEmpty();
    }

    @Test
    void onlyTheOldestPendingRowOfAnAggregateIsInFlight() {
        CompletableFuture<SendResult<String, String>> pending = new CompletableFuture<>();
        kafka.behaviour = record -> pending;
        Row first = store.add("a", T0.minusSeconds(3));
        Row second = store.add("a", T0.minusSeconds(2));
        store.add("b", T0.minusSeconds(1));
        OutboxRelay relay = relay();

        assertThat(relay.relayOnce()).isEqualTo(2); // first of "a" and the "b" row
        assertThat(second.attempts).isZero();
        assertThat(kafka.sent).extracting(ProducerRecord::key).containsExactly("a", "b");

        pending.complete(null);
        relay.awaitIdle(Duration.ofSeconds(5));
        assertThat(first.status).isEqualTo(OutboxStatus.PUBLISHED);
        kafka.behaviour = record -> CompletableFuture.completedFuture(null);
        assertThat(relay.relayOnce()).isEqualTo(1);
        relay.awaitIdle(Duration.ofSeconds(5));
        assertThat(second.status).isEqualTo(OutboxStatus.PUBLISHED);
    }

    @Test
    void sendsInFlightAreBoundedByTheBatchSize() {
        properties.getRelay().setBatchSize(2);
        CompletableFuture<SendResult<String, String>> pending = new CompletableFuture<>();
        kafka.behaviour = record -> pending;
        store.add("a", T0.minusSeconds(3));
        store.add("b", T0.minusSeconds(2));
        store.add("c", T0.minusSeconds(1));
        OutboxRelay relay = relay();

        assertThat(relay.relayOnce()).isEqualTo(2);
        assertThat(relay.relayOnce()).isZero();
        assertThat(store.claims).hasValue(1); // no claim at all while full
        assertThat(relay.inFlight()).isEqualTo(2);

        pending.complete(null);
        relay.awaitIdle(Duration.ofSeconds(5));
        assertThat(relay.relayOnce()).isEqualTo(1);
    }

    @Test
    void aSendThatIsNotAcknowledgedInTimeIsAFailedAttempt() {
        properties.getRelay().setSendTimeout(Duration.ofMillis(50));
        properties.getRelay().setLeaseDuration(Duration.ofSeconds(1));
        kafka.behaviour = record -> new CompletableFuture<>(); // never completes
        Row row = store.add("a", T0.minusSeconds(1));
        OutboxRelay relay = relay();

        relay.relayOnce();
        assertThat(relay.awaitIdle(Duration.ofSeconds(5))).isTrue();

        assertThat(row.status).isEqualTo(OutboxStatus.PENDING);
        assertThat(row.lastError).isEqualTo("TimeoutException: no broker acknowledgement within 50 ms");
        assertThat(row.nextAttemptAt).isEqualTo(T0.plusSeconds(1));
    }

    @Test
    void aSendThatThrowsOrAnUnbuildableRecordIsAFailedAttempt() {
        kafka.behaviour = record -> {
            throw new IllegalStateException("producer closed");
        };
        Row thrown = store.add("a", T0.minusSeconds(2));
        Row badJson = store.add("b", T0.minusSeconds(1));
        badJson.payload = "{not json";
        OutboxRelay relay = relay();

        assertThat(relay.relayOnce()).isEqualTo(2);
        relay.awaitIdle(Duration.ofSeconds(5));

        assertThat(thrown.lastError).isEqualTo("IllegalStateException: producer closed");
        assertThat(badJson.lastError).startsWith("JsonParseException");
        assertThat(kafka.sent).hasSize(1); // the bad row never reached send()
        assertThat(metrics.failed).hasValue(2);
    }

    @Test
    void rowsWhoseLeaseCouldEndDuringTheSendAreNotSent() {
        Row row = store.add("a", T0.minusSeconds(1));
        // tick starts at T0 (lease until T0 + 30 s); by the time the row would be sent it is T0 + 25 s,
        // later than lease − send-timeout (T0 + 20 s).
        OutboxRelay relay = relay(new StepClock(T0, T0.plusSeconds(25)), new FixedRandom(false));

        assertThat(relay.relayOnce()).isEqualTo(1);
        relay.awaitIdle(Duration.ofSeconds(5));

        assertThat(kafka.sent).isEmpty();
        assertThat(row.status).isEqualTo(OutboxStatus.PENDING);
        assertThat(row.lastError).contains(OutboxRelay.LEASE_DEADLINE_ERROR);
        assertThat(row.attempts).isEqualTo(1);
    }

    @Test
    void reapedRowsAreCountedAsDead() {
        store.reapResult.add(new DeadEvent(UUID.randomUUID(), "test.ThingHappened", 10, "lease expired after max attempts"));
        relay().relayOnce();
        assertThat(metrics.dead).hasValue(1);
    }

    @Test
    void cleanupDeletesBatchByBatchUntilABatchIsNotFull() {
        properties.getRelay().setBatchSize(2);
        store.deleteResults.add(2);
        store.deleteResults.add(2);
        store.deleteResults.add(1);
        store.deleteResults.add(2); // never reached

        assertThat(relay().cleanup()).isEqualTo(5);
    }

    @Test
    void errorsAreTruncatedTo2000Characters() {
        String error = OutboxRelay.describe(new IllegalStateException("x".repeat(5000)));
        assertThat(error).hasSize(OutboxRelay.MAX_ERROR_LENGTH);
    }

    @Test
    void errorsIncludeTheCause() {
        String error = OutboxRelay.describe(new java.util.concurrent.CompletionException(
                new IllegalStateException("send failed", new java.io.IOException("connection refused"))));
        assertThat(error).isEqualTo("IllegalStateException: send failed (cause: IOException: connection refused)");
    }

    @Test
    void anInvalidConfigurationFailsAtConstruction() {
        properties.getRelay().setLeaseDuration(Duration.ofSeconds(5)); // < send-timeout 10 s
        assertThatThrownBy(this::relay).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("lease-duration");
    }
}
