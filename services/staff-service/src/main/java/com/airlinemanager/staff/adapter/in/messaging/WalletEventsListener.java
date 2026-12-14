package com.airlinemanager.staff.adapter.in.messaging;

import com.airlinemanager.outbox.EventEnvelope;
import com.airlinemanager.staff.application.port.in.HandleWalletAnswerUseCase;
import com.airlinemanager.staff.application.port.in.WalletAnswerCommand;
import com.airlinemanager.staff.domain.model.AnswerOutcome;
import com.airlinemanager.staff.domain.model.PlayerId;
import com.airlinemanager.staff.domain.model.WalletAnswer;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.core.JsonProcessingException;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.UUID;

import static com.airlinemanager.staff.adapter.in.messaging.EnvelopeReader.required;

/**
 * The wallet's answers to this service's requests (a hiring or a payroll day). Answers to other askers' requests
 * (unknown request id) and other wallet events are ignored.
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

    @KafkaListener(id = "staff-wallet-events", idIsGroup = false, topics = ConsumedTopics.WALLET_EVENTS)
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
        PlayerId playerId = Facts.player(envelope, p.playerId());
        var outcome = handleAnswer.handle(new WalletAnswerCommand(envelope.eventId(), KINDS.get(envelope.eventType()),
                requestId, playerId));
        if (outcome.applied() == AnswerOutcome.REFUND_REQUESTED) {
            log.warn("{} {} for hiring {} of player {} arrived after the hiring timed out: refund requested",
                    envelope.eventType(), envelope.eventId(), requestId, playerId);
        } else if (outcome.kind() != HandleWalletAnswerUseCase.Outcome.Kind.UNKNOWN_REQUEST) {
            log.info("{} {} for request {} of player {}: {}", envelope.eventType(), envelope.eventId(), requestId,
                    playerId, outcome);
        }
    }
}
