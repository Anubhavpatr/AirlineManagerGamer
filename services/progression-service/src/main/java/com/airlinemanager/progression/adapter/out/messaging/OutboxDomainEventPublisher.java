package com.airlinemanager.progression.adapter.out.messaging;

import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.domaincore.DomainEventPublisher;
import com.airlinemanager.outbox.OutboxMessage;
import com.airlinemanager.outbox.OutboxWriter;
import com.airlinemanager.progression.adapter.out.messaging.ProgressionPayloads.CharacteristicPointsAllocatedPayloadV1;
import com.airlinemanager.progression.adapter.out.messaging.ProgressionPayloads.RankRecordedPayloadV1;
import com.airlinemanager.progression.adapter.out.messaging.ProgressionPayloads.StarsChangedPayloadV1;
import com.airlinemanager.progression.domain.event.CharacteristicPointsAllocated;
import com.airlinemanager.progression.domain.event.RankRecorded;
import com.airlinemanager.progression.domain.event.StarsChanged;
import com.airlinemanager.progression.domain.model.PlayerId;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Maps domain events to outbox rows in the caller's transaction, on {@code progression.standing.events.v1}
 * keyed by player id (one player's progression events stay in order).
 */
@Component
class OutboxDomainEventPublisher implements DomainEventPublisher {

    static final String STANDING_AGGREGATE = "Standing";
    static final String RANKING_AGGREGATE = "Ranking";
    static final String POINTS_AGGREGATE = "CharacteristicPoints";
    static final String STARS_CHANGED = "progression.StarsChanged";
    static final String RANK_RECORDED = "progression.RankRecorded";
    static final String CHARACTERISTIC_POINTS_ALLOCATED = "progression.CharacteristicPointsAllocated";

    private final OutboxWriter outboxWriter;

    OutboxDomainEventPublisher(OutboxWriter outboxWriter) {
        this.outboxWriter = outboxWriter;
    }

    @Override
    public void publish(List<? extends DomainEvent> events) {
        outboxWriter.write(events.stream().map(OutboxDomainEventPublisher::toOutboxMessage).toList());
    }

    static OutboxMessage toOutboxMessage(DomainEvent event) {
        return switch (event) {
            case StarsChanged e -> message(e, STANDING_AGGREGATE, e.playerId(), STARS_CHANGED,
                    new StarsChangedPayloadV1(e.playerId().toString(), e.gameDay().toString(), e.stars(),
                            e.previousStars(), e.tier().name(), e.sevenDayAverage()));
            case RankRecorded e -> message(e, RANKING_AGGREGATE, e.playerId(), RANK_RECORDED,
                    new RankRecordedPayloadV1(e.playerId().toString(), e.gameDay().toString(), e.position(),
                            e.previousPosition(), e.players(), e.sevenDayAverage(), e.stars(), e.tier().name()));
            case CharacteristicPointsAllocated e -> message(e, POINTS_AGGREGATE, e.playerId(),
                    CHARACTERISTIC_POINTS_ALLOCATED, new CharacteristicPointsAllocatedPayloadV1(e.playerId().toString(),
                            e.characteristic().name(), e.points(), e.total(), e.unallocated(),
                            e.allocatedAt().toString()));
            default -> throw new IllegalArgumentException("No integration mapping for " + event.getClass().getName());
        };
    }

    private static OutboxMessage message(DomainEvent event, String aggregateType, PlayerId playerId, String eventType,
                                         Object payload) {
        return new OutboxMessage(event.eventId(), aggregateType, playerId.toString(), eventType, 1,
                ProgressionTopics.STANDING_EVENTS, payload, event.occurredAt());
    }
}
