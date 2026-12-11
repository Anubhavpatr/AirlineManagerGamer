package com.airlinemanager.player.adapter.in.messaging;

import com.airlinemanager.outbox.EventEnvelope;
import com.airlinemanager.player.application.port.in.CreatePlayerForUserAccountCommand;
import com.airlinemanager.player.application.port.in.CreatePlayerForUserAccountUseCase;
import com.airlinemanager.player.domain.model.DisplayName;
import com.airlinemanager.player.domain.model.PlayerId;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/**
 * Creates a player for every registered user account. Duplicates are dropped by event id inside
 * the use case's transaction (inbox). Errors: retried with backoff, then dead-lettered; records
 * that can never succeed go to the DLT at once (see {@code KafkaConsumerConfig}).
 */
@Component
class UserRegisteredListener {

    private static final Logger log = LoggerFactory.getLogger(UserRegisteredListener.class);

    private final CreatePlayerForUserAccountUseCase createPlayer;
    private final ObjectMapper objectMapper;

    UserRegisteredListener(CreatePlayerForUserAccountUseCase createPlayer, ObjectMapper objectMapper) {
        this.createPlayer = createPlayer;
        this.objectMapper = objectMapper;
    }

    @KafkaListener(topics = IdentityEvents.USER_EVENTS_TOPIC)
    void onUserEvent(ConsumerRecord<String, String> record) throws JsonProcessingException {
        EventEnvelope envelope = objectMapper.readValue(record.value(), EventEnvelope.class);
        if (!IdentityEvents.USER_REGISTERED.equals(envelope.eventType())) {
            return; // other user-account events are not ours to handle
        }
        if (envelope.eventVersion() != 1) {
            throw new UnprocessableEventException("Unsupported " + envelope.eventType()
                    + " version " + envelope.eventVersion());
        }
        if (envelope.eventId() == null || envelope.payload() == null) {
            throw new UnprocessableEventException("Envelope without eventId or payload");
        }
        UserRegisteredV1 payload = objectMapper.treeToValue(envelope.payload(), UserRegisteredV1.class);

        var outcome = createPlayer.createPlayer(new CreatePlayerForUserAccountCommand(
                envelope.eventId(),
                PlayerId.of(payload.userId()),
                new DisplayName(payload.username())));

        log.info("UserRegistered {} for player {}: {}", envelope.eventId(), payload.userId(), outcome);
    }
}
