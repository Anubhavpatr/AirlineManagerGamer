package com.airlinemanager.domaincore;

import java.util.List;

/**
 * Shared output port. Implementations must take part in the caller's transaction (the
 * transactional outbox): an event is published if and only if the business change commits.
 * Never implement this with a direct Kafka send.
 */
public interface DomainEventPublisher {

    void publish(List<? extends DomainEvent> events);
}
