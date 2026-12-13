package com.airlinemanager.progression.adapter.in.messaging;

import com.airlinemanager.outbox.EventEnvelope;
import com.airlinemanager.progression.application.port.in.PlayerNameFact;
import com.airlinemanager.progression.application.port.in.ReplicatePlayerNameUseCase;
import com.airlinemanager.progression.domain.model.PlayerId;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.core.JsonProcessingException;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import java.util.Set;

import static com.airlinemanager.progression.adapter.in.messaging.EnvelopeReader.required;

/** Display names from {@code player.player.events.v1} (the ranking shows them). Only the name is read. */
@Component
class PlayerEventsListener {

    private static final Logger log = LoggerFactory.getLogger(PlayerEventsListener.class);
    private static final Set<String> HANDLED = Set.of(ConsumedTopics.PLAYER_CREATED,
            ConsumedTopics.PLAYER_PROFILE_UPDATED);

    /** Our reading of {@code player.PlayerCreated} v1 and {@code player.PlayerProfileUpdated} v1. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record PlayerV1(String playerId, String displayName) {
    }

    private final ReplicatePlayerNameUseCase replicate;
    private final EnvelopeReader reader;

    PlayerEventsListener(ReplicatePlayerNameUseCase replicate, EnvelopeReader reader) {
        this.replicate = replicate;
        this.reader = reader;
    }

    @KafkaListener(id = "progression-player-events", idIsGroup = false, topics = ConsumedTopics.PLAYER_EVENTS)
    void onPlayerEvent(ConsumerRecord<String, String> record) throws JsonProcessingException {
        EventEnvelope envelope = reader.read(record.value(), HANDLED);
        if (envelope == null) {
            return;
        }
        PlayerV1 p = reader.payload(envelope, PlayerV1.class);
        String name = required(p.displayName(), envelope.eventType() + ".displayName").strip();
        if (name.isEmpty()) {
            throw new UnprocessableEventException(envelope.eventType() + " with a blank displayName");
        }
        PlayerId player;
        try {
            player = PlayerId.of(required(p.playerId(), envelope.eventType() + ".playerId"));
        } catch (UnprocessableEventException e) {
            throw e;
        } catch (RuntimeException e) {
            throw new UnprocessableEventException(envelope.eventType() + " with a malformed playerId");
        }
        var outcome = replicate.playerName(new PlayerNameFact(envelope.eventId(), envelope.occurredAt(), player, name));
        log.info("{} {} for player {}: {}", envelope.eventType(), envelope.eventId(), player, outcome);
    }
}
