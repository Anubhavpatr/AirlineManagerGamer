package com.airlinemanager.progression.adapter.in.messaging;

import com.airlinemanager.progression.application.port.in.CacheGameClockUseCase;
import com.airlinemanager.progression.application.port.in.GameWorldStartedFact;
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

import static com.airlinemanager.progression.adapter.in.messaging.EnvelopeReader.required;

/** Caches the game clock settings from {@code world.world.events.v1} in the database (the ranking runs after each game midnight). */
@Component
class WorldEventsListener {

    private static final Logger log = LoggerFactory.getLogger(WorldEventsListener.class);
    private static final Set<String> HANDLED = Set.of(ConsumedTopics.GAME_WORLD_STARTED);

    /** Our reading of {@code world.GameWorldStarted} v1. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record GameWorldStartedV1(String worldId, String gameEpoch, String startedAt, Integer speed) {
    }

    private final CacheGameClockUseCase cacheGameClock;
    private final EnvelopeReader reader;

    WorldEventsListener(CacheGameClockUseCase cacheGameClock, EnvelopeReader reader) {
        this.cacheGameClock = cacheGameClock;
        this.reader = reader;
    }

    @KafkaListener(id = "progression-world-events", idIsGroup = false, topics = ConsumedTopics.WORLD_EVENTS)
    void onWorldEvent(ConsumerRecord<String, String> record) throws JsonProcessingException {
        EventEnvelope envelope = reader.read(record.value(), HANDLED);
        if (envelope == null) {
            return;
        }
        GameWorldStartedV1 p = reader.payload(envelope, GameWorldStartedV1.class);
        int speed = required(p.speed(), "GameWorldStarted.speed");
        if (speed < 1) {
            throw new UnprocessableEventException("GameWorldStarted with speed " + speed);
        }
        var outcome = cacheGameClock.gameWorldStarted(new GameWorldStartedFact(envelope.eventId(),
                envelope.occurredAt(), instant(p.gameEpoch(), "gameEpoch"), instant(p.startedAt(), "startedAt"),
                speed));
        log.info("{} {} for world {}: {}", envelope.eventType(), envelope.eventId(), envelope.aggregateId(), outcome);
    }

    private static Instant instant(String value, String field) {
        try {
            return Instant.parse(required(value, "GameWorldStarted." + field));
        } catch (DateTimeParseException e) {
            throw new UnprocessableEventException("GameWorldStarted with a malformed " + field);
        }
    }
}
