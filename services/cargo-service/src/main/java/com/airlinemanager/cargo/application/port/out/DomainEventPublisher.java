package com.airlinemanager.cargo.application.port.out;

import com.airlinemanager.domaincore.DomainEvent;

import java.util.List;

/** Publishes domain events with the caller's transaction (transactional outbox). */
public interface DomainEventPublisher {

    void publish(List<? extends DomainEvent> events);
}
