package com.airlinemanager.fleet.adapter.in.messaging;

import com.airlinemanager.fleet.application.port.in.HandleWalletAnswerUseCase;
import com.airlinemanager.fleet.application.port.in.HandleWalletAnswerUseCase.Outcome;
import com.airlinemanager.fleet.application.port.in.WalletAnswerCommand;
import com.airlinemanager.fleet.domain.model.CancelReason;
import com.airlinemanager.fleet.domain.model.PlayerId;
import com.airlinemanager.fleet.domain.model.RequestId;
import com.airlinemanager.outbox.EventEnvelope;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.core.JsonProcessingException;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import java.util.Set;

import static com.airlinemanager.fleet.adapter.in.messaging.EnvelopeReader.required;

/**
 * The wallet's answers to aircraft debit requests (purchase, checks). Every other wallet event is
 * ignored, and so are answers to requests no aircraft of this player made (routes', for instance).
 */
@Component
class WalletEventsListener {

    private static final Logger log = LoggerFactory.getLogger(WalletEventsListener.class);
    private static final Set<String> HANDLED = Set.of(ConsumedTopics.WALLET_DEBITED,
            ConsumedTopics.WALLET_DEBIT_REJECTED);

    /** Our reading of {@code wallet.WalletDebited} v1 / {@code wallet.WalletDebitRejected} v1. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record WalletAnswerV1(String playerId, String requestId, String rejectionCode) {
    }

    private final HandleWalletAnswerUseCase handleAnswer;
    private final EnvelopeReader reader;

    WalletEventsListener(HandleWalletAnswerUseCase handleAnswer, EnvelopeReader reader) {
        this.handleAnswer = handleAnswer;
        this.reader = reader;
    }

    @KafkaListener(id = "fleet-wallet-events", idIsGroup = false, topics = ConsumedTopics.WALLET_EVENTS)
    void onWalletEvent(ConsumerRecord<String, String> record) throws JsonProcessingException {
        EventEnvelope envelope = reader.read(record.value(), HANDLED);
        if (envelope == null) {
            return;
        }
        String type = envelope.eventType();
        WalletAnswerV1 p = reader.payload(envelope, WalletAnswerV1.class);
        RequestId requestId = RequestId.of(required(p.requestId(), type + ".requestId"));
        PlayerId playerId = PlayerId.of(required(p.playerId(), type + ".playerId"));
        WalletAnswerCommand command = ConsumedTopics.WALLET_DEBITED.equals(type)
                ? WalletAnswerCommand.debited(envelope.eventId(), requestId, playerId)
                : WalletAnswerCommand.rejected(envelope.eventId(), requestId, playerId,
                        new CancelReason(required(p.rejectionCode(), type + ".rejectionCode")));

        Outcome outcome = handleAnswer.handle(command);

        if (outcome == Outcome.REFUND_REQUESTED) {
            log.warn("{} {} for request {} of player {} arrived after the request expired: refund requested "
                    + "(wallet.CreditRequested, reason aircraft.refund)", type, envelope.eventId(), requestId, playerId);
        } else if (outcome != Outcome.UNKNOWN_REQUEST) {
            log.info("{} {} for request {} of player {}: {}", type, envelope.eventId(), requestId, playerId, outcome);
        }
    }
}
