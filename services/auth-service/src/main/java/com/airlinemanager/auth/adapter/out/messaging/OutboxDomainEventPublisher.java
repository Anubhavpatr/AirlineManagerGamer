package com.airlinemanager.auth.adapter.out.messaging;

import com.airlinemanager.auth.domain.event.UserRegistered;
import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.domaincore.DomainEventPublisher;
import com.airlinemanager.outbox.OutboxMessage;
import com.airlinemanager.outbox.OutboxWriter;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Maps Identity domain events to integration events and writes them to the outbox in the caller's
 * transaction. {@code OutboxRelay} publishes them to Kafka after commit.
 */
@Component
class OutboxDomainEventPublisher implements DomainEventPublisher {

    static final String AGGREGATE_TYPE = "UserAccount";

    private final OutboxWriter outboxWriter;

    OutboxDomainEventPublisher(OutboxWriter outboxWriter) {
        this.outboxWriter = outboxWriter;
    }

    @Override
    public void publish(List<? extends DomainEvent> events) {
        outboxWriter.write(events.stream().map(OutboxDomainEventPublisher::toOutboxMessage).toList());
    }

    private static OutboxMessage toOutboxMessage(DomainEvent event) {
        if (event instanceof UserRegistered e) {
            return new OutboxMessage(
                    e.eventId(), AGGREGATE_TYPE, e.userId().toString(),
                    "identity.UserRegistered", 1, IdentityTopics.USER_EVENTS,
                    new UserRegisteredPayloadV1(e.userId().toString(), e.username().value(), e.email().value()),
                    e.occurredAt());
        }
        throw new IllegalArgumentException("No integration mapping for " + event.getClass().getName());
    }
}
