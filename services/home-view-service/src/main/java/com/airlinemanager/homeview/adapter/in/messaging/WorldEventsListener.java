package com.airlinemanager.homeview.adapter.in.messaging;

import com.airlinemanager.homeview.application.port.in.GameWorldStartedFact;
import com.airlinemanager.homeview.application.port.in.ProjectGameWorldUseCase;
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

/** Caches the game clock settings from {@code world.world.events.v1}. */
@Component
class WorldEventsListener {

    private static final Logger log = LoggerFactory.getLogger(WorldEventsListener.class);
    private static final Set<String> HANDLED = Set.of(WorldEvents.GAME_WORLD_STARTED);

    @JsonIgnoreProperties(ignoreUnknown = true)
    record GameWorldStartedV1(String worldId, String gameEpoch, String startedAt, Integer speed) {
    }

    private final ProjectGameWorldUseCase projectGameWorld;
    private final EnvelopeReader reader;

    WorldEventsListener(ProjectGameWorldUseCase projectGameWorld, EnvelopeReader reader) {
        this.projectGameWorld = projectGameWorld;
        this.reader = reader;
    }

    @KafkaListener(id = "home-view-world-events", topics = WorldEvents.WORLD_TOPIC)
    void onWorldEvent(ConsumerRecord<String, String> record) throws JsonProcessingException {
        EventEnvelope envelope = reader.read(record.value(), HANDLED);
        if (envelope == null) {
            return;
        }
        GameWorldStartedV1 p = reader.payload(envelope, GameWorldStartedV1.class);
        if (p.speed() == null) {
            throw new UnprocessableEventException("GameWorldStarted without speed");
        }
        var outcome = projectGameWorld.gameWorldStarted(new GameWorldStartedFact(envelope.eventId(),
                envelope.occurredAt(), instant(p.gameEpoch(), "gameEpoch"), instant(p.startedAt(), "startedAt"),
                p.speed()));
        log.info("{} {} for world {}: {}", envelope.eventType(), envelope.eventId(), envelope.aggregateId(), outcome);
    }

    private static Instant instant(String value, String field) {
        if (value == null) {
            throw new UnprocessableEventException("GameWorldStarted without " + field);
        }
        try {
            return Instant.parse(value);
        } catch (DateTimeParseException e) {
            throw new UnprocessableEventException("GameWorldStarted with a malformed " + field);
        }
    }
}
