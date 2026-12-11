package com.airlinemanager.wallet.adapter.in.messaging;

import com.airlinemanager.outbox.EventEnvelope;
import com.airlinemanager.wallet.application.port.in.OpenWalletForPlayerCommand;
import com.airlinemanager.wallet.application.port.in.OpenWalletForPlayerUseCase;
import com.airlinemanager.wallet.domain.model.PlayerId;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/**
 * Opens a wallet for every new player. Duplicates are dropped by event id inside the use case's
 * transaction (inbox). Other player events are ignored. Errors: retried with backoff, then
 * dead-lettered; records that can never succeed go to the DLT at once (see KafkaConsumerConfig).
 */
@Component
class PlayerCreatedListener {

    private static final Logger log = LoggerFactory.getLogger(PlayerCreatedListener.class);

    private final OpenWalletForPlayerUseCase openWallet;
    private final ObjectMapper objectMapper;

    PlayerCreatedListener(OpenWalletForPlayerUseCase openWallet, ObjectMapper objectMapper) {
        this.openWallet = openWallet;
        this.objectMapper = objectMapper;
    }

    @KafkaListener(topics = PlayerEvents.PLAYER_EVENTS_TOPIC)
    void onPlayerEvent(ConsumerRecord<String, String> record) throws JsonProcessingException {
        EventEnvelope envelope = objectMapper.readValue(record.value(), EventEnvelope.class);
        if (!PlayerEvents.PLAYER_CREATED.equals(envelope.eventType())) {
            return; // e.g. player.PlayerProfileUpdated: not ours to handle
        }
        if (envelope.eventVersion() != 1) {
            throw new UnprocessableEventException("Unsupported " + envelope.eventType()
                    + " version " + envelope.eventVersion());
        }
        if (envelope.eventId() == null || envelope.payload() == null) {
            throw new UnprocessableEventException("Envelope without eventId or payload");
        }
        PlayerCreatedV1 payload = objectMapper.treeToValue(envelope.payload(), PlayerCreatedV1.class);

        var outcome = openWallet.openWallet(
                new OpenWalletForPlayerCommand(envelope.eventId(), PlayerId.of(payload.playerId())));

        log.info("PlayerCreated {} for player {}: {}", envelope.eventId(), payload.playerId(), outcome);
    }
}
