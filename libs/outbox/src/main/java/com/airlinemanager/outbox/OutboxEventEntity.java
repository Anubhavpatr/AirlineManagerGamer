package com.airlinemanager.outbox;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.UUID;

/**
 * JPA mapping of {@code outbox_event}. Each service creates the table in its own Flyway migrations.
 *
 * <p>The entity is only used to <b>insert</b> rows ({@link OutboxWriter}) and to read them in tests.
 * The relay state ({@code status}, {@code next_attempt_at}, {@code locked_until}, {@code lock_token},
 * {@code dead_at}, {@code attempts}, {@code last_error}, {@code published_at}) is changed only by the
 * fenced native statements in {@link JpaOutboxStore} (ADR 0018), so those columns are read-only here
 * and new rows take the database defaults ({@code PENDING}, due {@code now()}).
 */
@Entity
@Table(name = "outbox_event")
public class OutboxEventEntity {

    @Id
    private UUID id;

    @Column(name = "aggregate_type", nullable = false, length = 100)
    private String aggregateType;

    @Column(name = "aggregate_id", nullable = false, length = 100)
    private String aggregateId;

    @Column(name = "event_type", nullable = false, length = 150)
    private String eventType;

    @Column(name = "event_version", nullable = false)
    private int eventVersion;

    @Column(name = "topic", nullable = false, length = 200)
    private String topic;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "payload", nullable = false, columnDefinition = "jsonb")
    private String payload;

    @Column(name = "occurred_at", nullable = false)
    private Instant occurredAt;

    @Column(name = "published_at", insertable = false, updatable = false)
    private Instant publishedAt;

    @Column(name = "attempts", nullable = false, insertable = false, updatable = false)
    private int attempts;

    @Column(name = "last_error", columnDefinition = "text", insertable = false, updatable = false)
    private String lastError;

    @Column(name = "status", nullable = false, length = 10, insertable = false, updatable = false)
    private String status;

    @Column(name = "next_attempt_at", nullable = false, insertable = false, updatable = false)
    private Instant nextAttemptAt;

    @Column(name = "locked_until", insertable = false, updatable = false)
    private Instant lockedUntil;

    @Column(name = "lock_token", insertable = false, updatable = false)
    private UUID lockToken;

    @Column(name = "dead_at", insertable = false, updatable = false)
    private Instant deadAt;

    protected OutboxEventEntity() {
    }

    OutboxEventEntity(OutboxMessage message, String payloadJson) {
        this.id = message.id();
        this.aggregateType = message.aggregateType();
        this.aggregateId = message.aggregateId();
        this.eventType = message.eventType();
        this.eventVersion = message.eventVersion();
        this.topic = message.topic();
        this.payload = payloadJson;
        this.occurredAt = message.occurredAt();
    }

    public UUID getId() { return id; }
    public String getAggregateType() { return aggregateType; }
    public String getAggregateId() { return aggregateId; }
    public String getEventType() { return eventType; }
    public int getEventVersion() { return eventVersion; }
    public String getTopic() { return topic; }
    public String getPayload() { return payload; }
    public Instant getOccurredAt() { return occurredAt; }
    public Instant getPublishedAt() { return publishedAt; }
    public int getAttempts() { return attempts; }
    public String getLastError() { return lastError; }
    /** {@code null} only for an entity persisted in the current session (the database default applies). */
    public OutboxStatus getStatus() { return status == null ? null : OutboxStatus.valueOf(status); }
    public Instant getNextAttemptAt() { return nextAttemptAt; }
    public Instant getLockedUntil() { return lockedUntil; }
    public UUID getLockToken() { return lockToken; }
    public Instant getDeadAt() { return deadAt; }
}
