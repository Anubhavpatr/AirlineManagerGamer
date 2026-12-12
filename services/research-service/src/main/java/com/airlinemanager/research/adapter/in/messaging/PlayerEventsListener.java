package com.airlinemanager.research.adapter.in.messaging;

import com.airlinemanager.outbox.EventEnvelope;
import com.airlinemanager.research.application.port.in.OpenResearchProfileUseCase;
import com.airlinemanager.research.application.port.in.PlayerCreatedFact;
import com.airlinemanager.research.domain.model.PlayerId;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.core.JsonProcessingException;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import java.util.Set;

import static com.airlinemanager.research.adapter.in.messaging.EnvelopeReader.required;

/** Opens a research profile from {@code player.PlayerCreated} v1; other player events are ignored. */
@Component
class PlayerEventsListener {

    private static final Logger log = LoggerFactory.getLogger(PlayerEventsListener.class);
    private static final Set<String> HANDLED = Set.of(ConsumedTopics.PLAYER_CREATED);

    /** Our reading of {@code player.PlayerCreated} v1: only the player id. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record PlayerCreatedV1(String playerId) {
    }

    private final OpenResearchProfileUseCase openProfile;
    private final EnvelopeReader reader;

    PlayerEventsListener(OpenResearchProfileUseCase openProfile, EnvelopeReader reader) {
        this.openProfile = openProfile;
        this.reader = reader;
    }

    @KafkaListener(id = "research-player-events", idIsGroup = false, topics = ConsumedTopics.PLAYER_EVENTS)
    void onPlayerEvent(ConsumerRecord<String, String> record) throws JsonProcessingException {
        EventEnvelope envelope = reader.read(record.value(), HANDLED);
        if (envelope == null) {
            return;
        }
        PlayerCreatedV1 p = reader.payload(envelope, PlayerCreatedV1.class);
        PlayerId playerId = PlayerId.of(required(p.playerId(), "PlayerCreated.playerId"));
        var outcome = openProfile.playerCreated(new PlayerCreatedFact(envelope.eventId(), envelope.occurredAt(),
                playerId));
        log.info("{} {} for player {}: {}", envelope.eventType(), envelope.eventId(), playerId, outcome);
    }
}
