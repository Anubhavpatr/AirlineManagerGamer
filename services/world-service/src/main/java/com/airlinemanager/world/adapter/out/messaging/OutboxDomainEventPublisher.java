package com.airlinemanager.world.adapter.out.messaging;

import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.domaincore.DomainEventPublisher;
import com.airlinemanager.outbox.OutboxMessage;
import com.airlinemanager.outbox.OutboxWriter;
import com.airlinemanager.world.domain.event.GameWorldStarted;
import org.springframework.stereotype.Component;

import java.util.List;

/** Maps World domain events to integration events in the outbox (caller's transaction). */
@Component
class OutboxDomainEventPublisher implements DomainEventPublisher {

    static final String AGGREGATE_TYPE = "GameWorld";

    private final OutboxWriter outboxWriter;

    OutboxDomainEventPublisher(OutboxWriter outboxWriter) {
        this.outboxWriter = outboxWriter;
    }

    @Override
    public void publish(List<? extends DomainEvent> events) {
        outboxWriter.write(events.stream().map(OutboxDomainEventPublisher::toOutboxMessage).toList());
    }

    static OutboxMessage toOutboxMessage(DomainEvent event) {
        if (event instanceof GameWorldStarted e) {
            return new OutboxMessage(e.eventId(), AGGREGATE_TYPE, e.worldId().value(),
                    "world.GameWorldStarted", 1, WorldTopics.WORLD_EVENTS,
                    new GameWorldStartedPayloadV1(e.worldId().value(), e.gameEpoch().toString(),
                            e.startedAt().toString(), e.speed().factor()),
                    e.occurredAt());
        }
        throw new IllegalArgumentException("No integration mapping for " + event.getClass().getName());
    }
}
