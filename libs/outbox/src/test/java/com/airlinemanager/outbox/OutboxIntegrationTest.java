package com.airlinemanager.outbox;

import com.airlinemanager.outbox.testapp.OutboxTestApplication;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManager;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.core.KafkaTemplate;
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
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Tag("integration")
@Testcontainers
@SpringBootTest(classes = OutboxTestApplication.class, properties = {
        "spring.application.name=test-service",
        "spring.jpa.hibernate.ddl-auto=validate",
        "spring.sql.init.mode=always",
        "spring.sql.init.schema-locations=classpath:outbox-schema.sql",
        "outbox.relay.enabled=false" // tests drive the relay by hand
})
class OutboxIntegrationTest {

    static final String TOPIC = "test.thing.events.v1";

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
        registry.add("spring.kafka.producer.acks", () -> "all");
    }

    @Autowired EntityManager entityManager;
    @Autowired PlatformTransactionManager transactionManager;
    @Autowired OutboxWriter writer;
    @Autowired OutboxRelay relay;
    @Autowired ProcessedEventStore processedEvents;
    @Autowired OutboxProperties properties;

    TransactionTemplate tx;
    final ObjectMapper mapper = OutboxAutoConfiguration.outboxObjectMapper();

    @BeforeEach
    void clean() {
        tx = new TransactionTemplate(transactionManager);
        tx.executeWithoutResult(s -> {
            entityManager.createQuery("DELETE FROM OutboxEventEntity").executeUpdate();
            entityManager.createQuery("DELETE FROM ProcessedEventEntity").executeUpdate();
        });
    }

    record ThingHappenedV1(String thingId, String name) {
    }

    private OutboxMessage message(String aggregateId, Instant at) {
        return new OutboxMessage(UUID.randomUUID(), "Thing", aggregateId, "test.ThingHappened", 1,
                TOPIC, new ThingHappenedV1(aggregateId, "n-" + aggregateId), at);
    }

    private OutboxEventEntity row(OutboxMessage m) {
        return tx.execute(s -> entityManager.find(OutboxEventEntity.class, m.id()));
    }

    private long rowCount(String where) {
        return tx.execute(s -> entityManager
                .createQuery("SELECT count(e) FROM OutboxEventEntity e " + where, Long.class)
                .getSingleResult());
    }

    private OutboxRelay relayWith(KafkaTemplate<String, String> kafka) {
        return new OutboxRelay(entityManager, tx, kafka, mapper, properties, "test-service", Clock.systemUTC());
    }

    @Test
    void writerRefusesToRunOutsideATransaction() {
        assertThatThrownBy(() -> writer.write(List.of(message("a", Instant.now()))))
                .isInstanceOf(org.springframework.transaction.IllegalTransactionStateException.class);
        assertThatThrownBy(() -> new OutboxWriter(entityManager, mapper).write(List.of(message("a", Instant.now()))))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void rolledBackTransactionLeavesNoOutboxRow() {
        tx.executeWithoutResult(status -> {
            writer.write(List.of(message("a", Instant.now())));
            status.setRollbackOnly();
        });

        assertThat(rowCount("")).isZero();
    }

    @Test
    void relayPublishesEnvelopeWithKeyAndHeadersInOrder() throws Exception {
        Instant t0 = Instant.parse("2026-12-11T04:14:51Z");
        OutboxMessage first = message("agg-1", t0);
        OutboxMessage second = message("agg-1", t0.plusSeconds(1));
        tx.executeWithoutResult(s -> writer.write(List.of(second, first)));

        assertThat(relay.relayOnce()).isEqualTo(2);
        assertThat(relay.relayOnce()).isZero();
        assertThat(rowCount("WHERE e.publishedAt IS NULL")).isZero();

        List<ConsumerRecord<String, String>> records = consumeAll(2);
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
    void failedSendStopsTheBatchAndRecordsTheError() {
        Instant t0 = Instant.now();
        OutboxMessage m1 = message("a", t0);
        OutboxMessage m2 = message("b", t0.plusMillis(1));
        OutboxMessage m3 = message("c", t0.plusMillis(2));
        tx.executeWithoutResult(s -> writer.write(List.of(m1, m2, m3)));

        AtomicInteger sends = new AtomicInteger();
        KafkaTemplate<String, String> failingOnSecond = new KafkaTemplate<>(
                new DefaultKafkaProducerFactory<>(Map.of())) {
            @Override
            public CompletableFuture<SendResult<String, String>> send(ProducerRecord<String, String> record) {
                if (sends.incrementAndGet() == 2) {
                    return CompletableFuture.failedFuture(new IllegalStateException("broker down"));
                }
                return CompletableFuture.completedFuture(null);
            }
        };

        OutboxRelay failingRelay = relayWith(failingOnSecond);
        assertThat(failingRelay.relayOnce()).isEqualTo(1);
        assertThat(sends.get()).isEqualTo(2); // m3 was never attempted

        assertThat(row(m1).getPublishedAt()).isNotNull();
        assertThat(row(m2).getPublishedAt()).isNull();
        assertThat(row(m3).getPublishedAt()).isNull();
        assertThat(row(m2).getAttempts()).isEqualTo(1);
        assertThat(row(m2).getLastError()).contains("broker down");

        // Broker back: the next pass resumes from m2, preserving order.
        sends.set(10);
        assertThat(failingRelay.relayOnce()).isEqualTo(2);
        assertThat(row(m2).getLastError()).isNull();
    }

    @Test
    void onlyOneReplicaRelaysAtATime() {
        tx.executeWithoutResult(s -> writer.write(List.of(message("a", Instant.now()))));
        long key = OutboxRelay.advisoryLockKey("test-service");

        // Another "replica" holds the lock in its own open transaction.
        tx.executeWithoutResult(s -> {
            assertThat(AdvisoryLocks.tryLockForTransaction(entityManager, key)).isTrue();
            Integer published = CompletableFuture.supplyAsync(relay::relayOnce).join();
            assertThat(published).isZero();
        });

        assertThat(relay.relayOnce()).isEqualTo(1);
    }

    @Test
    void advisoryLockBlocksASecondTransactionUntilTheFirstCommits() throws Exception {
        long key = AdvisoryLocks.key("identity.username", "pilot1");
        List<String> order = java.util.Collections.synchronizedList(new ArrayList<>());

        CompletableFuture<Void> second;
        java.util.concurrent.CountDownLatch firstHasLock = new java.util.concurrent.CountDownLatch(1);
        CompletableFuture<Void> first = CompletableFuture.runAsync(() -> tx.executeWithoutResult(s -> {
            AdvisoryLocks.lockForTransaction(entityManager, key);
            firstHasLock.countDown();
            sleep(500);
            order.add("first-done");
        }));
        firstHasLock.await();
        second = CompletableFuture.runAsync(() -> tx.executeWithoutResult(s -> {
            AdvisoryLocks.lockForTransaction(entityManager, key);
            order.add("second-got-lock");
        }));
        CompletableFuture.allOf(first, second).join();

        assertThat(order).containsExactly("first-done", "second-got-lock");
    }

    @Test
    void cleanupDeletesOnlyOldPublishedRows() {
        OutboxMessage old = message("a", Instant.now());
        OutboxMessage recent = message("b", Instant.now());
        OutboxMessage pending = message("c", Instant.now());
        tx.executeWithoutResult(s -> writer.write(List.of(old, recent, pending)));
        tx.executeWithoutResult(s -> {
            entityManager.find(OutboxEventEntity.class, old.id()).markPublished(Instant.now().minus(Duration.ofDays(8)));
            entityManager.find(OutboxEventEntity.class, recent.id()).markPublished(Instant.now());
        });

        assertThat(relay.cleanup()).isEqualTo(1);
        assertThat(rowCount("")).isEqualTo(2);
    }

    @Test
    void processedEventStoreDetectsDuplicatesPerConsumer() {
        UUID eventId = UUID.randomUUID();

        assertThat((boolean) tx.execute(s -> processedEvents.markProcessed("player-service", eventId))).isTrue();
        assertThat((boolean) tx.execute(s -> processedEvents.markProcessed("player-service", eventId))).isFalse();
        assertThat((boolean) tx.execute(s -> processedEvents.markProcessed("wallet-service", eventId))).isTrue();
        assertThatThrownBy(() -> processedEvents.markProcessed("player-service", UUID.randomUUID()))
                .isInstanceOf(IllegalStateException.class);
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private List<ConsumerRecord<String, String>> consumeAll(int expected) {
        try (KafkaConsumer<String, String> consumer = new KafkaConsumer<>(Map.of(
                ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, KAFKA.getBootstrapServers(),
                ConsumerConfig.GROUP_ID_CONFIG, "test-" + UUID.randomUUID(),
                ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest",
                ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class,
                ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class))) {
            consumer.subscribe(List.of(TOPIC));
            List<ConsumerRecord<String, String>> records = new ArrayList<>();
            long deadline = System.currentTimeMillis() + 30_000;
            while (records.size() < expected && System.currentTimeMillis() < deadline) {
                consumer.poll(Duration.ofMillis(500)).forEach(records::add);
            }
            return records;
        }
    }
}
