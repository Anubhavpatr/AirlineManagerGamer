package com.airlinemanager.outbox;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.header.internals.RecordHeader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

/**
 * Polling publisher (ARCHITECTURE.md section 7). Each run, in one transaction:
 * <ol>
 *   <li>take a per-service advisory lock, so only one replica relays (keeps per-aggregate order);</li>
 *   <li>lock the oldest unpublished rows;</li>
 *   <li>send them in order and wait for the broker ack; mark each as published;</li>
 *   <li>on the first failure, record the error and <b>stop the batch</b>: skipping ahead would
 *       break ordering.</li>
 * </ol>
 * Delivery is at-least-once: a send that timed out may still have reached the broker, so the same
 * {@code eventId} can be published twice. Consumers de-duplicate with {@link ProcessedEventStore}.
 */
public class OutboxRelay {

    private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);

    private static final String SELECT_BATCH = """
            SELECT id, aggregate_type, aggregate_id, event_type, event_version, topic,
                   payload::text AS payload, occurred_at
              FROM outbox_event
             WHERE published_at IS NULL
             ORDER BY occurred_at, id
             LIMIT ?
               FOR UPDATE
            """;
    private static final String MARK_PUBLISHED =
            "UPDATE outbox_event SET published_at = now(), last_error = NULL WHERE id = ?";
    private static final String MARK_FAILED =
            "UPDATE outbox_event SET attempts = attempts + 1, last_error = ? WHERE id = ?";
    private static final String DELETE_PUBLISHED =
            "DELETE FROM outbox_event WHERE published_at IS NOT NULL AND published_at < ?";

    private final JdbcTemplate jdbcTemplate;
    private final TransactionTemplate transactionTemplate;
    private final KafkaTemplate<String, String> kafkaTemplate;
    private final ObjectMapper objectMapper;
    private final OutboxProperties properties;
    private final String producer;
    private final long lockKey;

    public OutboxRelay(JdbcTemplate jdbcTemplate,
                       TransactionTemplate transactionTemplate,
                       KafkaTemplate<String, String> kafkaTemplate,
                       ObjectMapper objectMapper,
                       OutboxProperties properties,
                       String producer) {
        this.jdbcTemplate = jdbcTemplate;
        this.transactionTemplate = transactionTemplate;
        this.kafkaTemplate = kafkaTemplate;
        this.objectMapper = objectMapper;
        this.properties = properties;
        this.producer = producer;
        this.lockKey = advisoryLockKey(producer);
    }

    /** Runs one relay pass. Returns how many rows were published. */
    public int relayOnce() {
        Integer published = transactionTemplate.execute(status -> {
            Boolean locked = jdbcTemplate.queryForObject(
                    "SELECT pg_try_advisory_xact_lock(?)", Boolean.class, lockKey);
            if (!Boolean.TRUE.equals(locked)) {
                return 0; // another replica is the active relay
            }
            List<Row> batch = jdbcTemplate.query(SELECT_BATCH, (rs, i) -> new Row(
                    rs.getObject("id", UUID.class),
                    rs.getString("aggregate_type"),
                    rs.getString("aggregate_id"),
                    rs.getString("event_type"),
                    rs.getInt("event_version"),
                    rs.getString("topic"),
                    rs.getString("payload"),
                    rs.getTimestamp("occurred_at").toInstant()
            ), properties.getRelay().getBatchSize());

            int count = 0;
            for (Row row : batch) {
                try {
                    send(row);
                    jdbcTemplate.update(MARK_PUBLISHED, row.id());
                    count++;
                } catch (Exception e) {
                    String error = describe(e);
                    log.warn("Outbox relay could not publish event {} ({}) to {}: {}. Stopping batch.",
                            row.id(), row.eventType(), row.topic(), error);
                    jdbcTemplate.update(MARK_FAILED, error, row.id());
                    break;
                }
            }
            return count;
        });
        return published == null ? 0 : published;
    }

    /** Deletes published rows older than {@code outbox.retention}. Returns rows deleted. */
    public int cleanup() {
        Instant cutoff = Instant.now().minus(properties.getRetention());
        return transactionTemplate.execute(status ->
                jdbcTemplate.update(DELETE_PUBLISHED, Timestamp.from(cutoff)));
    }

    private void send(Row row) throws Exception {
        EventEnvelope envelope = new EventEnvelope(
                row.id(), row.eventType(), row.eventVersion(), row.aggregateType(), row.aggregateId(),
                row.occurredAt(), producer, objectMapper.readTree(row.payload()));
        ProducerRecord<String, String> record = new ProducerRecord<>(
                row.topic(), row.aggregateId(), objectMapper.writeValueAsString(envelope));
        record.headers()
                .add(new RecordHeader(EventHeaders.EVENT_ID, bytes(row.id().toString())))
                .add(new RecordHeader(EventHeaders.EVENT_TYPE, bytes(row.eventType())))
                .add(new RecordHeader(EventHeaders.EVENT_VERSION, bytes(Integer.toString(row.eventVersion()))));
        try {
            kafkaTemplate.send(record)
                    .get(properties.getRelay().getSendTimeout().toMillis(), TimeUnit.MILLISECONDS);
        } catch (ExecutionException e) {
            throw e.getCause() instanceof Exception cause ? cause : e;
        }
    }

    private static byte[] bytes(String s) {
        return s.getBytes(StandardCharsets.UTF_8);
    }

    private static String describe(Exception e) {
        String message = e.getClass().getSimpleName() + (e.getMessage() == null ? "" : ": " + e.getMessage());
        return message.length() > 2000 ? message.substring(0, 2000) : message;
    }

    /** Stable 64-bit FNV-1a hash, so every replica of one service contends for the same lock. */
    static long advisoryLockKey(String producer) {
        long hash = 0xcbf29ce484222325L;
        for (byte b : ("outbox-relay:" + producer).getBytes(StandardCharsets.UTF_8)) {
            hash ^= (b & 0xff);
            hash *= 0x100000001b3L;
        }
        return hash;
    }

    private record Row(UUID id, String aggregateType, String aggregateId, String eventType,
                       int eventVersion, String topic, String payload, Instant occurredAt) {
    }
}
