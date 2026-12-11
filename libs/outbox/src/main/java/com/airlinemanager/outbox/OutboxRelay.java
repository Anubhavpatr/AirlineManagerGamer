package com.airlinemanager.outbox;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.header.internals.RecordHeader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

/**
 * Polling publisher (ARCHITECTURE.md section 7). Each run, in one transaction:
 * <ol>
 *   <li>take a per-service advisory lock, so only one replica relays (keeps per-aggregate order);</li>
 *   <li>lock the oldest unpublished rows ({@code PESSIMISTIC_WRITE}, i.e. {@code FOR UPDATE});</li>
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
            SELECT e FROM OutboxEventEntity e
             WHERE e.publishedAt IS NULL
             ORDER BY e.occurredAt, e.id
            """;
    private static final String DELETE_PUBLISHED =
            "DELETE FROM OutboxEventEntity e WHERE e.publishedAt IS NOT NULL AND e.publishedAt < :cutoff";

    private final EntityManager entityManager;
    private final TransactionTemplate transactionTemplate;
    private final KafkaTemplate<String, String> kafkaTemplate;
    private final ObjectMapper objectMapper;
    private final OutboxProperties properties;
    private final String producer;
    private final Clock clock;
    private final long lockKey;

    public OutboxRelay(EntityManager entityManager,
                       TransactionTemplate transactionTemplate,
                       KafkaTemplate<String, String> kafkaTemplate,
                       ObjectMapper objectMapper,
                       OutboxProperties properties,
                       String producer,
                       Clock clock) {
        this.entityManager = entityManager;
        this.transactionTemplate = transactionTemplate;
        this.kafkaTemplate = kafkaTemplate;
        this.objectMapper = objectMapper;
        this.properties = properties;
        this.producer = producer;
        this.clock = clock;
        this.lockKey = advisoryLockKey(producer);
    }

    /** Runs one relay pass. Returns how many rows were published. */
    public int relayOnce() {
        Integer published = transactionTemplate.execute(status -> {
            if (!AdvisoryLocks.tryLockForTransaction(entityManager, lockKey)) {
                return 0; // another replica is the active relay
            }
            List<OutboxEventEntity> batch = entityManager
                    .createQuery(SELECT_BATCH, OutboxEventEntity.class)
                    .setLockMode(LockModeType.PESSIMISTIC_WRITE)
                    .setMaxResults(properties.getRelay().getBatchSize())
                    .getResultList();

            int count = 0;
            for (OutboxEventEntity row : batch) {
                try {
                    send(row);
                    row.markPublished(clock.instant());
                    count++;
                } catch (Exception e) {
                    String error = describe(e);
                    log.warn("Outbox relay could not publish event {} ({}) to {}: {}. Stopping batch.",
                            row.getId(), row.getEventType(), row.getTopic(), error);
                    row.markFailed(error);
                    break;
                }
            }
            return count; // dirty entities are flushed on commit
        });
        return published == null ? 0 : published;
    }

    /** Deletes published rows older than {@code outbox.relay.retention}. Returns rows deleted. */
    public int cleanup() {
        Instant cutoff = clock.instant().minus(properties.getRelay().getRetention());
        Integer deleted = transactionTemplate.execute(status -> entityManager
                .createQuery(DELETE_PUBLISHED)
                .setParameter("cutoff", cutoff)
                .executeUpdate());
        return deleted == null ? 0 : deleted;
    }

    private void send(OutboxEventEntity row) throws Exception {
        EventEnvelope envelope = new EventEnvelope(
                row.getId(), row.getEventType(), row.getEventVersion(), row.getAggregateType(),
                row.getAggregateId(), row.getOccurredAt(), producer, objectMapper.readTree(row.getPayload()));
        ProducerRecord<String, String> record = new ProducerRecord<>(
                row.getTopic(), row.getAggregateId(), objectMapper.writeValueAsString(envelope));
        record.headers()
                .add(new RecordHeader(EventHeaders.EVENT_ID, bytes(row.getId().toString())))
                .add(new RecordHeader(EventHeaders.EVENT_TYPE, bytes(row.getEventType())))
                .add(new RecordHeader(EventHeaders.EVENT_VERSION, bytes(Integer.toString(row.getEventVersion()))));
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

    static long advisoryLockKey(String producer) {
        return AdvisoryLocks.key("outbox-relay", producer);
    }
}
