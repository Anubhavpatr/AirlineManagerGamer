package com.airlinemanager.outbox;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.io.Serializable;
import java.time.Instant;
import java.util.UUID;

/**
 * JPA mapping of the consumer inbox {@code processed_event}. Rows are inserted by
 * {@link ProcessedEventStore}; the mapping exists so {@code ddl-auto=validate} checks the table.
 */
@Entity
@Table(name = "processed_event")
public class ProcessedEventEntity {

    @EmbeddedId
    private Key key;

    @Column(name = "processed_at", nullable = false)
    private Instant processedAt;

    protected ProcessedEventEntity() {
    }

    public Key getKey() { return key; }
    public Instant getProcessedAt() { return processedAt; }

    @Embeddable
    public record Key(
            @Column(name = "consumer", nullable = false, length = 100) String consumer,
            @Column(name = "event_id", nullable = false) UUID eventId
    ) implements Serializable {
    }
}
