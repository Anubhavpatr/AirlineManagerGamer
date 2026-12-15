package com.airlinemanager.cargo.adapter.in.messaging;

import com.airlinemanager.cargo.application.port.in.HandleWalletAnswerUseCase;
import com.airlinemanager.cargo.application.port.in.WalletAnswerCommand;
import com.airlinemanager.cargo.domain.model.PlayerId;
import com.airlinemanager.cargo.domain.model.WalletAnswer;
import com.airlinemanager.outbox.EventEnvelope;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.core.JsonProcessingException;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.UUID;

import static com.airlinemanager.cargo.adapter.in.messaging.EnvelopeReader.required;

/**
 * The wallet's answers to the cargo days' requests from {@code wallet.wallet.events.v1}. Answers to other askers'
 * requests (unknown request id) and other wallet events are ignored.
 */
@Component
class WalletEventsListener {

    private static final Logger log = LoggerFactory.getLogger(WalletEventsListener.class);
    private static final Map<String, WalletAnswer> KINDS = Map.of(
            ConsumedTopics.WALLET_CREDITED, WalletAnswer.CREDITED,
            ConsumedTopics.WALLET_DEBITED, WalletAnswer.DEBITED,
            ConsumedTopics.WALLET_DEBIT_REJECTED, WalletAnswer.DEBIT_REJECTED);

    /** Our reading of the wallet answers v1: only what correlates them. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record WalletAnswerV1(String playerId, String requestId) {
    }

    private final HandleWalletAnswerUseCase handleAnswer;
    private final EnvelopeReader reader;

    WalletEventsListener(HandleWalletAnswerUseCase handleAnswer, EnvelopeReader reader) {
        this.handleAnswer = handleAnswer;
        this.reader = reader;
    }

    @KafkaListener(id = "cargo-wallet-events", idIsGroup = false, topics = ConsumedTopics.WALLET_EVENTS)
    void onWalletEvent(ConsumerRecord<String, String> record) throws JsonProcessingException {
        EventEnvelope envelope = reader.read(record.value(), KINDS.keySet());
        if (envelope == null) {
            return;
        }
        WalletAnswerV1 p = reader.payload(envelope, WalletAnswerV1.class);
        UUID requestId;
        try {
            requestId = UUID.fromString(required(p.requestId(), envelope.eventType() + ".requestId"));
        } catch (IllegalArgumentException e) {
            throw new UnprocessableEventException(envelope.eventType() + " with a malformed requestId");
        }
        PlayerId playerId = PlayerId.of(required(p.playerId(), envelope.eventType() + ".playerId"));
        var outcome = handleAnswer.handle(new WalletAnswerCommand(envelope.eventId(), KINDS.get(envelope.eventType()),
                requestId, playerId));
        if (outcome != HandleWalletAnswerUseCase.Outcome.UNKNOWN_REQUEST) {
            log.info("{} {} for cargo request {} of player {}: {}", envelope.eventType(), envelope.eventId(), requestId,
                    playerId, outcome);
        }
    }
}
