package com.airlinemanager.domaincore;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Base class for aggregate roots. Records domain events during a state change; the application
 * service pulls them after saving and hands them to {@link DomainEventPublisher}.
 *
 * @param <ID> the typed identifier of the aggregate (e.g. {@code UserId})
 */
public abstract class AggregateRoot<ID> {

    private final List<DomainEvent> domainEvents = new ArrayList<>();

    public abstract ID id();

    protected final void registerEvent(DomainEvent event) {
        domainEvents.add(Objects.requireNonNull(event, "event"));
    }

    /** Returns the recorded events and clears them, so each event is published exactly once. */
    public final List<DomainEvent> pullDomainEvents() {
        List<DomainEvent> events = List.copyOf(domainEvents);
        domainEvents.clear();
        return events;
    }

    /** Read-only view of events recorded but not yet pulled. Useful in tests. */
    public final List<DomainEvent> peekDomainEvents() {
        return List.copyOf(domainEvents);
    }
}
