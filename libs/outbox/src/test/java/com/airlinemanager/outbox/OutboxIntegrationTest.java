package com.airlinemanager.outbox;

import com.airlinemanager.outbox.testapp.OutboxTestApplication;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManager;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.core.ProducerFactory;
import org.springframework.kafka.support.SendResult;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.kafka.KafkaContainer;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Relay against real PostgreSQL and Kafka (ADR 0018). Needs Docker: runs with
 * {@code ./gradlew integrationTest} (CI), not in {@code build}.
 */
@Tag("integration")
@Testcontainers
@SpringBootTest(classes = OutboxTestApplication.class, properties = {
        "spring.application.name=test-service",
        "spring.jpa.hibernate.ddl-auto=validate",
        "spring.sql.init.mode=always",
        "spring.sql.init.schema-locations=classpath:outbox-schema.sql",
        "spring.kafka.producer.key-serializer=org.apache.kafka.common.serialization.StringSerializer",
        "spring.kafka.producer.value-serializer=org.apache.kafka.common.serialization.StringSerializer",
        "outbox.relay.enabled=false" // tests drive the relays by hand
})
class OutboxIntegrationTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    @Container
    static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka:4.4.0");

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.kafka.bootstrap-servers", KAFKA::getBootstrapServers);
    }

    @Autowired EntityManager entityManager;
    @Autowired PlatformTransactionManager transactionManager;
    @Autowired OutboxWriter writer;
    @Autowired OutboxRelay relay;
    @Autowired ProcessedEventStore processedEvents;
    @Autowired KafkaTemplate<String, String> kafkaTemplate;
    @Autowired ProducerFactory<String, String> producerFactory;

    TransactionTemplate tx;
    final ObjectMapper mapper = OutboxAutoConfiguration.outboxObjectMapper();
    final List<OutboxRelay> created = new ArrayList<>();

    @BeforeEach
    void clean() {
        tx = new TransactionTemplate(transactionManager);
        tx.executeWithoutResult(s -> {
            entityManager.createQuery("DELETE FROM OutboxEventEntity").executeUpdate();
            entityManager.createQuery("DELETE FROM ProcessedEventEntity").executeUpdate();
        });
    }

    @AfterEach
    void closeRelays() {
        created.forEach(OutboxRelay::close);
    }

    // ---------------------------------------------------------------- helpers

    record ThingHappenedV1(String thingId, String name) {
    }

    /** A clock the test moves by hand; starts after the database's now() so new rows are due. */
    static final class MutableClock extends Clock {
        private volatile Instant now = Instant.now().plusSeconds(1).truncatedTo(ChronoUnit.MILLIS);

        void advance(Duration d) { now = now.plus(d); }
        @Override public Instant instant() { return now; }
        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return this; }
    }

    /** No broker: answers each send with {@code behaviour}. For tests about the database side. */
    static KafkaTemplate<String, String> fakeKafka(
            Function<ProducerRecord<String, String>, CompletableFuture<SendResult<String, String>>> behaviour) {
        return new KafkaTemplate<>(new DefaultKafkaProducerFactory<>(Map.of())) {
            @Override
            public CompletableFuture<SendResult<String, String>> send(ProducerRecord<String, String> record) {
                return behaviour.apply(record);
            }
        };
    }

    static String topic() {
        return "test.thing.events." + UUID.randomUUID();
    }

    private OutboxMessage message(String topic, String aggregateId, Instant at) {
        return new OutboxMessage(UUID.randomUUID(), "Thing", aggregateId, "test.ThingHappened", 1,
                topic, new ThingHappenedV1(aggregateId, "n-" + aggregateId), at);
    }

    private void write(OutboxMessage... messages) {
        tx.executeWithoutResult(s -> writer.write(List.of(messages)));
    }

    private OutboxEventEntity row(OutboxMessage m) {
        return tx.execute(s -> entityManager.find(OutboxEventEntity.class, m.id()));
    }

    private long count(String where) {
        return tx.execute(s -> entityManager
                .createQuery("SELECT count(e) FROM OutboxEventEntity e " + where, Long.class)
                .getSingleResult());
    }

    private long pending() {
        return count("WHERE e.status = 'PENDING'");
    }

    private void sql(String statement, Object... params) {
        tx.executeWithoutResult(s -> {
            var query = entityManager.createNativeQuery(statement);
            for (int i = 0; i < params.length; i++) {
                query.setParameter(i + 1, params[i]);
            }
            query.executeUpdate();
        });
    }

    private OutboxProperties properties(java.util.function.Consumer<OutboxProperties.Relay> change) {
        OutboxProperties properties = new OutboxProperties();
        change.accept(properties.getRelay());
        return properties;
    }

    private OutboxRelay newRelay(KafkaTemplate<String, String> kafka, Clock clock, OutboxProperties properties) {
        OutboxRelay replica = new OutboxRelay(new JpaOutboxStore(entityManager, transactionManager), kafka, mapper,
                properties, "test-service", clock, new Random(), OutboxMetrics.NOOP);
        created.add(replica);
        return replica;
    }

    private void tick(OutboxRelay replica) {
        replica.relayOnce();
        assertThat(replica.awaitIdle(Duration.ofSeconds(20))).isTrue();
    }

    private void drain(OutboxRelay replica) {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(60);
        while (pending() > 0) {
            assertThat(System.nanoTime() < deadline).as("drained within 60 s").isTrue();
            tick(replica);
        }
    }

    // ---------------------------------------------------------------- writer and wiring

    @Test
    void writerRefusesToRunOutsideATransaction() {
        assertThatThrownBy(() -> writer.write(List.of(message(topic(), "a", Instant.now()))))
                .isInstanceOf(org.springframework.transaction.IllegalTransactionStateException.class);
        assertThatThrownBy(() -> new OutboxWriter(entityManager, mapper).write(List.of(message(topic(), "a", Instant.now()))))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void rolledBackTransactionLeavesNoOutboxRow() {
        tx.executeWithoutResult(status -> {
            writer.write(List.of(message(topic(), "a", Instant.now())));
            status.setRollbackOnly();
        });

        assertThat(count("")).isZero();
    }

    @Test
    void aNewRowIsPendingAndDueAtOnce() {
        OutboxMessage m = message(topic(), "a", Instant.now());
        write(m);

        OutboxEventEntity row = row(m);
        assertThat(row.getStatus()).isEqualTo(OutboxStatus.PENDING);
        assertThat(row.getAttempts()).isZero();
        assertThat(row.getNextAttemptAt()).isBeforeOrEqualTo(Instant.now().plusSeconds(1));
        assertThat(row.getLockToken()).isNull();
        assertThat(row.getLockedUntil()).isNull();
    }

    @Test
    void producerDefaultsAreApplied() {
        assertThat(producerFactory.getConfigurationProperties())
                .containsEntry(ProducerConfig.ENABLE_IDEMPOTENCE_CONFIG, true)
                .containsKey(ProducerConfig.DELIVERY_TIMEOUT_MS_CONFIG);
        assertThat(String.valueOf(producerFactory.getConfigurationProperties().get(ProducerConfig.ACKS_CONFIG)))
                .isEqualTo("all");
    }

    @Test
    void theRelayRefusesToRunInsideATransaction() {
        assertThatThrownBy(() -> tx.executeWithoutResult(s -> relay.relayOnce()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("inside a database transaction");
    }

    // ---------------------------------------------------------------- publishing

    @Test
    void relayPublishesEnvelopeWithKeyAndHeadersInOrder() throws Exception {
        String topic = topic();
        Instant t0 = Instant.parse("2026-12-11T04:14:51Z");
        OutboxMessage first = message(topic, "agg-1", t0);
        OutboxMessage second = message(topic, "agg-1", t0.plusSeconds(1));
        write(second, first);

        drain(relay); // the auto-configured relay; system clock, so loop until both are out

        assertThat(row(first).getStatus()).isEqualTo(OutboxStatus.PUBLISHED);
        assertThat(row(second).getPublishedAt()).isAfterOrEqualTo(row(first).getPublishedAt());
        assertThat(row(first).getLockToken()).isNull();

        List<ConsumerRecord<String, String>> records = consume(topic, 2);
        assertThat(records).extracting(ConsumerRecord::key).containsOnly("agg-1");
        EventEnvelope e1 = mapper.readValue(records.get(0).value(), EventEnvelope.class);
        EventEnvelope e2 = mapper.readValue(records.get(1).value(), EventEnvelope.class);
        assertThat(e1.eventId()).isEqualTo(first.id());
        assertThat(e2.eventId()).isEqualTo(second.id());
        assertThat(e1.eventType()).isEqualTo("test.ThingHappened");
        assertThat(e1.eventVersion()).isEqualTo(1);
        assertThat(e1.producer()).isEqualTo("test-service");
        assertThat(e1.occurredAt()).isEqualTo(t0);
        assertThat(e1.payload().get("name").asText()).isEqualTo("n-agg-1");
        assertThat(new String(records.get(0).headers().lastHeader(EventHeaders.EVENT_ID).value(),
                StandardCharsets.UTF_8)).isEqualTo(first.id().toString());
    }

    @Test
    void twoReplicasPublishEveryRowAndKeepPerAggregateOrder() throws Exception {
        String topic = topic();
        Instant t0 = Instant.now().minusSeconds(60);
        Map<String, List<UUID>> expected = new LinkedHashMap<>();
        List<OutboxMessage> messages = new ArrayList<>();
        for (int i = 0; i < 100; i++) {
            String aggregate = "agg-" + (i % 10);
            OutboxMessage m = message(topic, aggregate, t0.plusMillis(i));
            messages.add(m);
            expected.computeIfAbsent(aggregate, k -> new ArrayList<>()).add(m.id());
        }
        write(messages.toArray(OutboxMessage[]::new));

        OutboxProperties small = properties(r -> r.setBatchSize(7));
        OutboxRelay replicaA = newRelay(kafkaTemplate, Clock.systemUTC(), small);
        OutboxRelay replicaB = newRelay(kafkaTemplate, Clock.systemUTC(), small);
        CompletableFuture<Void> a = CompletableFuture.runAsync(() -> drainConcurrently(replicaA));
        CompletableFuture<Void> b = CompletableFuture.runAsync(() -> drainConcurrently(replicaB));
        CompletableFuture.allOf(a, b).get(90, TimeUnit.SECONDS);

        assertThat(pending()).isZero();
        assertThat(count("WHERE e.status = 'PUBLISHED'")).isEqualTo(100);

        List<ConsumerRecord<String, String>> records = consume(topic, 100);
        Map<String, Set<UUID>> firstSeen = new LinkedHashMap<>();
        for (ConsumerRecord<String, String> record : records) {
            UUID id = mapper.readValue(record.value(), EventEnvelope.class).eventId();
            firstSeen.computeIfAbsent(record.key(), k -> new LinkedHashSet<>()).add(id);
        }
        // Never lost (at least once), and in occurred order per aggregate (first occurrence).
        expected.forEach((aggregate, ids) -> assertThat(firstSeen.get(aggregate)).containsExactlyElementsOf(ids));
    }

    private void drainConcurrently(OutboxRelay replica) {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(60);
        while (pending() > 0 && System.nanoTime() < deadline) {
            replica.relayOnce();
            replica.awaitIdle(Duration.ofSeconds(20));
        }
    }

    // ---------------------------------------------------------------- retry, backoff, DEAD

    @Test
    void aFailingRowIsRetriedWithGrowingDelayThenDeadWithoutBlockingOtherAggregates() {
        String topic = topic();
        MutableClock clock = new MutableClock();
        Instant t0 = clock.instant().minusSeconds(10);
        OutboxMessage bad1 = message(topic, "bad", t0);
        OutboxMessage bad2 = message(topic, "bad", t0.plusMillis(1));
        OutboxMessage good = message(topic, "good", t0.plusMillis(2));
        write(bad1, bad2, good);

        OutboxProperties props = properties(r -> {
            r.setMaxAttempts(3);
            r.setBackoffInitial(Duration.ofSeconds(1));
            r.setBackoffMultiplier(2.0);
            r.setBackoffMax(Duration.ofMinutes(1));
        });
        OutboxRelay replica = newRelay(fakeKafka(record -> "bad".equals(record.key())
                ? CompletableFuture.failedFuture(new IllegalStateException("broker rejected"))
                : CompletableFuture.completedFuture(null)), clock, props);

        // Attempt 1: bad1 fails, good is published. bad2 waits behind bad1.
        tick(replica);
        assertThat(row(good).getStatus()).isEqualTo(OutboxStatus.PUBLISHED);
        OutboxEventEntity afterFirst = row(bad1);
        assertThat(afterFirst.getAttempts()).isEqualTo(1);
        assertThat(afterFirst.getLastError()).contains("broker rejected");
        assertThat(afterFirst.getLockToken()).isNull();
        Duration firstDelay = Duration.between(clock.instant(), afterFirst.getNextAttemptAt());
        assertThat(firstDelay).isBetween(Duration.ofMillis(500), Duration.ofSeconds(1));
        assertThat(row(bad2).getAttempts()).isZero();

        // Not due yet: nothing is claimed (no hammering).
        assertThat(replica.relayOnce()).isZero();

        // Attempt 2 after the backoff: the delay grows (cap 2 s).
        clock.advance(Duration.ofSeconds(1));
        tick(replica);
        OutboxEventEntity afterSecond = row(bad1);
        assertThat(afterSecond.getAttempts()).isEqualTo(2);
        Duration secondDelay = Duration.between(clock.instant(), afterSecond.getNextAttemptAt());
        assertThat(secondDelay).isBetween(Duration.ofSeconds(1), Duration.ofSeconds(2));

        // Attempt 3 is the last: DEAD.
        clock.advance(Duration.ofSeconds(2));
        tick(replica);
        OutboxEventEntity dead = row(bad1);
        assertThat(dead.getStatus()).isEqualTo(OutboxStatus.DEAD);
        assertThat(dead.getAttempts()).isEqualTo(3);
        assertThat(dead.getDeadAt()).isEqualTo(clock.instant());
        assertThat(dead.getLastError()).contains("broker rejected");

        // The DEAD row no longer holds back its successor.
        tick(replica);
        assertThat(row(bad2).getAttempts()).isEqualTo(1);
    }

    // ---------------------------------------------------------------- leases, fencing, reaping

    @Test
    void anExpiredLeaseIsTakenOverByAnotherReplicaAndTheLateCallbackIsFenced() {
        OutboxMessage m = message(topic(), "a", Instant.now().minusSeconds(5));
        write(m);
        MutableClock clockA = new MutableClock();
        MutableClock clockB = new MutableClock();
        CompletableFuture<SendResult<String, String>> stuck = new CompletableFuture<>();
        OutboxRelay replicaA = newRelay(fakeKafka(record -> stuck), clockA, new OutboxProperties());
        OutboxRelay replicaB = newRelay(fakeKafka(record -> CompletableFuture.completedFuture(null)), clockB,
                new OutboxProperties());

        assertThat(replicaA.relayOnce()).isEqualTo(1);
        UUID tokenA = row(m).getLockToken();
        assertThat(tokenA).isNotNull();
        assertThat(row(m).getLockedUntil()).isEqualTo(clockA.instant().plusSeconds(30));

        assertThat(replicaB.relayOnce()).as("leased by A").isZero();

        clockB.advance(Duration.ofSeconds(31)); // A's lease expired
        tick(replicaB);
        OutboxEventEntity published = row(m);
        assertThat(published.getStatus()).isEqualTo(OutboxStatus.PUBLISHED);
        assertThat(published.getAttempts()).isEqualTo(2);
        assertThat(published.getPublishedAt()).isEqualTo(clockB.instant());

        // A's broker ack arrives late: its fenced update matches nothing.
        stuck.complete(null);
        assertThat(replicaA.awaitIdle(Duration.ofSeconds(20))).isTrue();
        assertThat(row(m).getPublishedAt()).isEqualTo(clockB.instant());
        assertThat(row(m).getStatus()).isEqualTo(OutboxStatus.PUBLISHED);
    }

    @Test
    void reapMarksRowsDeadWhoseLeaseExpiredAfterTheLastAttempt() {
        OutboxMessage m = message(topic(), "a", Instant.now().minusSeconds(5));
        write(m);
        MutableClock clock = new MutableClock();
        OutboxProperties oneAttempt = properties(r -> r.setMaxAttempts(1));
        OutboxRelay crashed = newRelay(fakeKafka(record -> new CompletableFuture<>()), clock, oneAttempt);
        assertThat(crashed.relayOnce()).isEqualTo(1); // "crashes" mid-send: never completes

        List<String> sentByOther = new ArrayList<>();
        OutboxRelay other = newRelay(fakeKafka(record -> {
            sentByOther.add(record.key());
            return CompletableFuture.completedFuture(null);
        }), clock, oneAttempt);

        assertThat(other.relayOnce()).as("lease still valid").isZero();
        assertThat(row(m).getStatus()).isEqualTo(OutboxStatus.PENDING);

        clock.advance(Duration.ofSeconds(31));
        assertThat(other.relayOnce()).isZero();
        OutboxEventEntity dead = row(m);
        assertThat(dead.getStatus()).isEqualTo(OutboxStatus.DEAD);
        assertThat(dead.getDeadAt()).isEqualTo(clock.instant());
        assertThat(dead.getLastError()).isEqualTo("lease expired after max attempts");
        assertThat(sentByOther).isEmpty();
    }

    @Test
    void claimSkipsRowsLockedByAnotherTransaction() throws Exception {
        OutboxMessage locked = message(topic(), "a", Instant.now().minusSeconds(5));
        OutboxMessage free = message(topic(), "b", Instant.now().minusSeconds(4));
        write(locked, free);
        JpaOutboxStore store = new JpaOutboxStore(entityManager, transactionManager);

        CountDownLatch holding = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        CompletableFuture<Void> other = CompletableFuture.runAsync(() -> tx.executeWithoutResult(s -> {
            entityManager.createNativeQuery("SELECT id FROM outbox_event WHERE id = ?1 FOR UPDATE")
                    .setParameter(1, locked.id()).getResultList();
            holding.countDown();
            await(release);
        }));
        assertThat(holding.await(10, TimeUnit.SECONDS)).isTrue();

        Instant now = Instant.now().plusSeconds(1);
        List<OutboxStore.ClaimedEvent> claimed = CompletableFuture
                .supplyAsync(() -> store.claim(now, now.plusSeconds(30), UUID.randomUUID(), 10, 10))
                .get(5, TimeUnit.SECONDS); // does not wait for the lock
        release.countDown();
        other.get(10, TimeUnit.SECONDS);

        assertThat(claimed).extracting(OutboxStore.ClaimedEvent::id).containsExactly(free.id());
    }

    // ---------------------------------------------------------------- cleanup

    @Test
    void cleanupDeletesOnlyOldPublishedRowsInBatchesAndKeepsDeadRows() {
        String topic = topic();
        Instant now = Instant.now();
        OutboxMessage old1 = message(topic, "a", now);
        OutboxMessage old2 = message(topic, "b", now);
        OutboxMessage old3 = message(topic, "c", now);
        OutboxMessage recent = message(topic, "d", now);
        OutboxMessage deadOld = message(topic, "e", now);
        OutboxMessage pending = message(topic, "f", now);
        write(old1, old2, old3, recent, deadOld, pending);
        Instant eightDaysAgo = now.minus(Duration.ofDays(8));
        for (OutboxMessage m : List.of(old1, old2, old3)) {
            sql("UPDATE outbox_event SET status = 'PUBLISHED', published_at = ?1 WHERE id = ?2", eightDaysAgo, m.id());
        }
        sql("UPDATE outbox_event SET status = 'PUBLISHED', published_at = ?1 WHERE id = ?2", now, recent.id());
        sql("UPDATE outbox_event SET status = 'DEAD', dead_at = ?1 WHERE id = ?2", eightDaysAgo, deadOld.id());

        OutboxRelay replica = newRelay(kafkaTemplate, Clock.systemUTC(), properties(r -> r.setBatchSize(2)));
        assertThat(replica.cleanup()).isEqualTo(3);

        Set<UUID> left = tx.execute(s -> entityManager
                .createQuery("SELECT e FROM OutboxEventEntity e", OutboxEventEntity.class).getResultList()
                .stream().map(OutboxEventEntity::getId).collect(Collectors.toSet()));
        assertThat(left).containsExactlyInAnyOrder(recent.id(), deadOld.id(), pending.id());
    }

    // ---------------------------------------------------------------- inbox and advisory locks

    @Test
    void processedEventStoreDetectsDuplicatesPerConsumer() {
        UUID eventId = UUID.randomUUID();

        assertThat((boolean) tx.execute(s -> processedEvents.markProcessed("player-service", eventId))).isTrue();
        assertThat((boolean) tx.execute(s -> processedEvents.markProcessed("player-service", eventId))).isFalse();
        assertThat((boolean) tx.execute(s -> processedEvents.markProcessed("wallet-service", eventId))).isTrue();
        assertThatThrownBy(() -> processedEvents.markProcessed("player-service", UUID.randomUUID()))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void advisoryLockBlocksASecondTransactionUntilTheFirstCommits() throws Exception {
        long key = AdvisoryLocks.key("identity.username", "pilot1");
        List<String> order = java.util.Collections.synchronizedList(new ArrayList<>());

        CountDownLatch firstHasLock = new CountDownLatch(1);
        CompletableFuture<Void> first = CompletableFuture.runAsync(() -> tx.executeWithoutResult(s -> {
            AdvisoryLocks.lockForTransaction(entityManager, key);
            firstHasLock.countDown();
            sleep(500);
            order.add("first-done");
        }));
        firstHasLock.await();
        CompletableFuture<Void> second = CompletableFuture.runAsync(() -> tx.executeWithoutResult(s -> {
            AdvisoryLocks.lockForTransaction(entityManager, key);
            order.add("second-got-lock");
        }));
        CompletableFuture.allOf(first, second).join();

        assertThat(order).containsExactly("first-done", "second-got-lock");
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static void await(CountDownLatch latch) {
        try {
            latch.await(10, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private List<ConsumerRecord<String, String>> consume(String topic, int expected) {
        try (KafkaConsumer<String, String> consumer = new KafkaConsumer<>(Map.of(
                ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, KAFKA.getBootstrapServers(),
                ConsumerConfig.GROUP_ID_CONFIG, "test-" + UUID.randomUUID(),
                ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest",
                ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class,
                ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class))) {
            consumer.subscribe(List.of(topic));
            List<ConsumerRecord<String, String>> records = new ArrayList<>();
            long deadline = System.currentTimeMillis() + 30_000;
            while (records.size() < expected && System.currentTimeMillis() < deadline) {
                consumer.poll(Duration.ofMillis(500)).forEach(records::add);
            }
            records.sort(Comparator.comparingInt(ConsumerRecord<String, String>::partition)
                    .thenComparingLong(ConsumerRecord::offset));
            return records;
        }
    }
}
