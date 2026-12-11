package com.airlinemanager.domaincore;

import java.time.Instant;
import java.util.UUID;

/**
 * A fact that happened inside a bounded context. Implement as an immutable, past-tense record.
 * {@link #eventId()} is globally unique and is what consumers de-duplicate on.
 */
public interface DomainEvent {

    UUID eventId();

    Instant occurredAt();
}
