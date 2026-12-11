package com.airlinemanager.player.adapter.out.messaging;

import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.domaincore.DomainEventPublisher;
import com.airlinemanager.outbox.OutboxMessage;
import com.airlinemanager.outbox.OutboxWriter;
import com.airlinemanager.player.domain.event.PlayerCreated;
import com.airlinemanager.player.domain.event.PlayerProfileUpdated;
import com.airlinemanager.player.domain.model.AvatarUrl;
import org.springframework.stereotype.Component;

import java.util.List;

/** Maps Player domain events to integration events in the outbox (caller's transaction). */
@Component
class OutboxDomainEventPublisher implements DomainEventPublisher {

    static final String AGGREGATE_TYPE = "Player";

    private final OutboxWriter outboxWriter;

    OutboxDomainEventPublisher(OutboxWriter outboxWriter) {
        this.outboxWriter = outboxWriter;
    }

    @Override
    public void publish(List<? extends DomainEvent> events) {
        outboxWriter.write(events.stream().map(OutboxDomainEventPublisher::toOutboxMessage).toList());
    }

    private static OutboxMessage toOutboxMessage(DomainEvent event) {
        if (event instanceof PlayerCreated e) {
            return message(e, e.playerId().toString(), "player.PlayerCreated",
                    new PlayerCreatedPayloadV1(e.playerId().toString(), e.displayName().value(),
                            avatar(e.avatarUrl()), e.rank().value()));
        }
        if (event instanceof PlayerProfileUpdated e) {
            return message(e, e.playerId().toString(), "player.PlayerProfileUpdated",
                    new PlayerProfileUpdatedPayloadV1(e.playerId().toString(), e.displayName().value(),
                            avatar(e.avatarUrl())));
        }
        throw new IllegalArgumentException("No integration mapping for " + event.getClass().getName());
    }

    private static OutboxMessage message(DomainEvent event, String playerId, String eventType, Object payload) {
        return new OutboxMessage(event.eventId(), AGGREGATE_TYPE, playerId, eventType, 1,
                PlayerTopics.PLAYER_EVENTS, payload, event.occurredAt());
    }

    private static String avatar(AvatarUrl avatarUrl) {
        return avatarUrl == null ? null : avatarUrl.value();
    }
}
