package com.airlinemanager.homeview.adapter.in.messaging;

import com.airlinemanager.homeview.application.port.in.PlayerCreatedFact;
import com.airlinemanager.homeview.application.port.in.PlayerProfileUpdatedFact;
import com.airlinemanager.homeview.application.port.in.ProjectPlayerUseCase;
import com.airlinemanager.homeview.application.port.in.ProjectionOutcome;
import com.airlinemanager.homeview.domain.model.PlayerId;
import com.airlinemanager.outbox.EventEnvelope;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.core.JsonProcessingException;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import java.util.Set;

/** Projects {@code player.player.events.v1} into the dashboard's player section. */
@Component
class PlayerEventsListener {

    private static final Logger log = LoggerFactory.getLogger(PlayerEventsListener.class);
    private static final Set<String> HANDLED = Set.of(SourceEvents.PLAYER_CREATED, SourceEvents.PLAYER_PROFILE_UPDATED);

    @JsonIgnoreProperties(ignoreUnknown = true)
    record PlayerCreatedV1(String playerId, String displayName, String avatarUrl, Integer rank) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record PlayerProfileUpdatedV1(String playerId, String displayName, String avatarUrl) {
    }

    private final ProjectPlayerUseCase projectPlayer;
    private final EnvelopeReader reader;

    PlayerEventsListener(ProjectPlayerUseCase projectPlayer, EnvelopeReader reader) {
        this.projectPlayer = projectPlayer;
        this.reader = reader;
    }

    @KafkaListener(id = "home-view-player-events", topics = SourceEvents.PLAYER_TOPIC)
    void onPlayerEvent(ConsumerRecord<String, String> record) throws JsonProcessingException {
        EventEnvelope envelope = reader.read(record.value(), HANDLED);
        if (envelope == null) {
            return;
        }
        ProjectionOutcome outcome;
        if (SourceEvents.PLAYER_CREATED.equals(envelope.eventType())) {
            PlayerCreatedV1 p = reader.payload(envelope, PlayerCreatedV1.class);
            if (p.rank() == null) {
                throw new UnprocessableEventException("PlayerCreated without rank");
            }
            outcome = projectPlayer.playerCreated(new PlayerCreatedFact(envelope.eventId(), envelope.occurredAt(),
                    PlayerId.of(p.playerId()), p.displayName(), p.avatarUrl(), p.rank()));
        } else {
            PlayerProfileUpdatedV1 p = reader.payload(envelope, PlayerProfileUpdatedV1.class);
            outcome = projectPlayer.playerProfileUpdated(new PlayerProfileUpdatedFact(envelope.eventId(),
                    envelope.occurredAt(), PlayerId.of(p.playerId()), p.displayName(), p.avatarUrl()));
        }
        log.info("{} {} for player {}: {}", envelope.eventType(), envelope.eventId(), envelope.aggregateId(), outcome);
    }
}
