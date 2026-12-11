package com.airlinemanager.outbox;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zaxxer.hikari.HikariDataSource;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.kafka.KafkaContainer;

import java.nio.charset.StandardCharsets;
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
class OutboxIntegrationTest {

    static final String TOPIC = "test.thing.events.v1";

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    @Container
    static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka:4.4.0");

    static HikariDataSource dataSource;
    static JdbcTemplate jdbc;
    static TransactionTemplate tx;
    static KafkaTemplate<String, String> kafkaTemplate;
    final ObjectMapper mapper = OutboxAutoConfiguration.outboxObjectMapper();
    final OutboxProperties properties = new OutboxProperties();

    @BeforeAll
    static void setUp() {
        dataSource = new HikariDataSource();
        dataSource.setJdbcUrl(POSTGRES.getJdbcUrl());
        dataSource.setUsername(POSTGRES.getUsername());
        dataSource.setPassword(POSTGRES.getPassword());
        new ResourceDatabasePopulator(new ClassPathResource("outbox-schema.sql")).execute(dataSource);
        jdbc = new JdbcTemplate(dataSource);
        tx = new TransactionTemplate(new DataSourceTransactionManager(dataSource));
        kafkaTemplate = new KafkaTemplate<>(new DefaultKafkaProducerFactory<>(Map.of(
                ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, KAFKA.getBootstrapServers(),
                ProducerConfig.ACKS_CONFIG, "all",
                ProducerConfig.ENABLE_IDEMPOTENCE_CONFIG, true,
                ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class,
                ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, StringSerializer.class)));
    }

    @AfterAll
    static void tearDown() {
        kafkaTemplate.destroy();
        dataSource.close();
    }

    @BeforeEach
    void clean() {
        jdbc.update("DELETE FROM outbox_event");
        jdbc.update("DELETE FROM processed_event");
    }

    record ThingHappenedV1(String thingId, String name) {
    }

    private OutboxMessage message(String aggregateId, Instant at) {
        return new OutboxMessage(UUID.randomUUID(), "Thing", aggregateId, "test.ThingHappened", 1,
                TOPIC, new ThingHappenedV1(aggregateId, "n-" + aggregateId), at);
    }

    private OutboxWriter writer() {
        return new OutboxWriter(jdbc, mapper);
    }

    @Test
    void writerRefusesToRunOutsideATransaction() {
        assertThatThrownBy(() -> writer().write(List.of(message("a", Instant.now()))))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void rolledBackTransactionLeavesNoOutboxRow() {
        tx.executeWithoutResult(status -> {
            writer().write(List.of(message("a", Instant.now())));
            status.setRollbackOnly();
        });

        assertThat(jdbc.queryForObject("SELECT count(*) FROM outbox_event", Integer.class)).isZero();
    }

    @Test
    void relayPublishesEnvelopeWithKeyAndHeadersInOrder() throws Exception {
        Instant t0 = Instant.parse("2026-12-11T04:14:51Z");
        OutboxMessage first = message("agg-1", t0);
        OutboxMessage second = message("agg-1", t0.plusSeconds(1));
        tx.executeWithoutResult(s -> writer().write(List.of(second, first)));

        OutboxRelay relay = new OutboxRelay(jdbc, tx, kafkaTemplate, mapper, properties, "test-service");
        assertThat(relay.relayOnce()).isEqualTo(2);
        assertThat(relay.relayOnce()).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM outbox_event WHERE published_at IS NULL", Integer.class)).isZero();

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
        tx.executeWithoutResult(s -> writer().write(List.of(m1, m2, m3)));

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

        OutboxRelay relay = new OutboxRelay(jdbc, tx, failingOnSecond, mapper, properties, "test-service");
        assertThat(relay.relayOnce()).isEqualTo(1);
        assertThat(sends.get()).isEqualTo(2); // m3 was never attempted

        assertThat(publishedAt(m1)).isNotNull();
        assertThat(publishedAt(m2)).isNull();
        assertThat(publishedAt(m3)).isNull();
        assertThat(jdbc.queryForMap("SELECT attempts, last_error FROM outbox_event WHERE id = ?", m2.id()))
                .containsEntry("attempts", 1)
                .hasEntrySatisfying("last_error", v -> assertThat((String) v).contains("broker down"));

        // Broker back: the next pass resumes from m2, preserving order.
        sends.set(10);
        assertThat(relay.relayOnce()).isEqualTo(2);
    }

    @Test
    void onlyOneReplicaRelaysAtATime() {
        tx.executeWithoutResult(s -> writer().write(List.of(message("a", Instant.now()))));
        OutboxRelay relay = new OutboxRelay(jdbc, tx, kafkaTemplate, mapper, properties, "test-service");
        long key = OutboxRelay.advisoryLockKey("test-service");

        // Another "replica" holds the lock in its own open transaction.
        TransactionTemplate other = new TransactionTemplate(new DataSourceTransactionManager(dataSource));
        other.executeWithoutResult(s -> {
            jdbc.queryForObject("SELECT pg_try_advisory_xact_lock(?)", Boolean.class, key);
            Integer published = runInNewThread(relay::relayOnce);
            assertThat(published).isZero();
        });

        assertThat(relay.relayOnce()).isEqualTo(1);
    }

    @Test
    void cleanupDeletesOnlyOldPublishedRows() {
        OutboxMessage old = message("a", Instant.now());
        OutboxMessage recent = message("b", Instant.now());
        OutboxMessage pending = message("c", Instant.now());
        tx.executeWithoutResult(s -> writer().write(List.of(old, recent, pending)));
        jdbc.update("UPDATE outbox_event SET published_at = now() - interval '8 days' WHERE id = ?", old.id());
        jdbc.update("UPDATE outbox_event SET published_at = now() WHERE id = ?", recent.id());

        OutboxRelay relay = new OutboxRelay(jdbc, tx, kafkaTemplate, mapper, properties, "test-service");
        assertThat(relay.cleanup()).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM outbox_event", Integer.class)).isEqualTo(2);
    }

    @Test
    void processedEventStoreDetectsDuplicatesPerConsumer() {
        ProcessedEventStore store = new ProcessedEventStore(jdbc);
        UUID eventId = UUID.randomUUID();

        assertThat((boolean) tx.execute(s -> store.markProcessed("player-service", eventId))).isTrue();
        assertThat((boolean) tx.execute(s -> store.markProcessed("player-service", eventId))).isFalse();
        assertThat((boolean) tx.execute(s -> store.markProcessed("wallet-service", eventId))).isTrue();
        assertThatThrownBy(() -> store.markProcessed("player-service", UUID.randomUUID()))
                .isInstanceOf(IllegalStateException.class);
    }

    private Object publishedAt(OutboxMessage m) {
        return jdbc.queryForObject("SELECT published_at FROM outbox_event WHERE id = ?", Object.class, m.id());
    }

    private static <T> T runInNewThread(java.util.concurrent.Callable<T> task) {
        try {
            return CompletableFuture.supplyAsync(() -> {
                try {
                    return task.call();
                } catch (Exception e) {
                    throw new RuntimeException(e);
                }
            }).get();
        } catch (Exception e) {
            throw new RuntimeException(e);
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
