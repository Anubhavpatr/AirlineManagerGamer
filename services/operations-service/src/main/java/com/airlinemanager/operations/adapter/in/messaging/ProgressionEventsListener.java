package com.airlinemanager.operations.adapter.in.messaging;

import com.airlinemanager.operations.application.port.in.CharacteristicAllocatedFact;
import com.airlinemanager.operations.application.port.in.ReplicateAllocationsUseCase;
import com.airlinemanager.operations.domain.model.Characteristic;
import com.airlinemanager.operations.domain.model.PlayerId;
import com.airlinemanager.outbox.EventEnvelope;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.core.JsonProcessingException;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.Set;

import static com.airlinemanager.operations.adapter.in.messaging.EnvelopeReader.required;

/**
 * Allocated research points from {@code progression.standing.events.v1} (round 9 brief, B4):
 * {@code CharacteristicPointsAllocated} v1 → {@code characteristic_allocation} (the larger total wins).
 * {@code StarsChanged}, {@code RankRecorded} and other events are ignored; an unknown characteristic (or
 * {@code SAFETY}) is ignored; {@code allocatedAt} may be absent ({@code occurredAt} then).
 */
@Component
class ProgressionEventsListener {

    private static final Logger log = LoggerFactory.getLogger(ProgressionEventsListener.class);
    static final Set<String> HANDLED = Set.of(ConsumedTopics.CHARACTERISTIC_POINTS_ALLOCATED);

    /** Our reading of {@code progression.CharacteristicPointsAllocated} v1. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record CharacteristicPointsAllocatedV1(String playerId, String characteristic, Integer total, String allocatedAt) {
    }

    private final ReplicateAllocationsUseCase replicate;
    private final EnvelopeReader reader;

    ProgressionEventsListener(ReplicateAllocationsUseCase replicate, EnvelopeReader reader) {
        this.replicate = replicate;
        this.reader = reader;
    }

    @KafkaListener(id = "operations-progression-events", idIsGroup = false, topics = ConsumedTopics.STANDING_EVENTS)
    void onProgressionEvent(ConsumerRecord<String, String> record) throws JsonProcessingException {
        EventEnvelope envelope = reader.read(record.value(), HANDLED);
        if (envelope == null) {
            return;
        }
        CharacteristicPointsAllocatedV1 p = reader.payload(envelope, CharacteristicPointsAllocatedV1.class);
        Characteristic characteristic = Characteristic.parseOrNull(p.characteristic());
        if (characteristic == null || !Characteristic.ALLOCATABLE.contains(characteristic)) {
            log.warn("{} {} names characteristic {}: ignored", envelope.eventType(), envelope.eventId(),
                    p.characteristic());
            return;
        }
        int total = required(p.total(), "CharacteristicPointsAllocated.total");
        var outcome = replicate.pointsAllocated(new CharacteristicAllocatedFact(envelope.eventId(),
                PlayerId.of(required(p.playerId(), "CharacteristicPointsAllocated.playerId")), characteristic, total,
                allocatedAt(p.allocatedAt(), envelope.occurredAt())));
        log.info("{} {} for player {}: {} total {}: {}", envelope.eventType(), envelope.eventId(), p.playerId(),
                characteristic, total, outcome);
    }

    static Instant allocatedAt(String value, Instant fallback) {
        if (value == null) {
            return fallback;
        }
        try {
            return Instant.parse(value);
        } catch (DateTimeParseException e) {
            return fallback;
        }
    }
}
