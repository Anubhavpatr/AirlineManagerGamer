package com.airlinemanager.network.adapter.in.messaging;

import com.airlinemanager.network.application.port.in.HandleWalletAnswerUseCase;
import com.airlinemanager.network.application.port.in.HandleWalletAnswerUseCase.Outcome;
import com.airlinemanager.network.application.port.in.WalletAnswerCommand;
import com.airlinemanager.network.domain.model.CancelReason;
import com.airlinemanager.network.domain.model.PlayerId;
import com.airlinemanager.network.domain.model.RequestId;
import com.airlinemanager.outbox.EventEnvelope;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/**
 * The wallet's answers to this service's debit requests (route, hub purchase, audit fee):
 * {@code WalletDebited} opens the route or hub or completes the audit, {@code WalletDebitRejected}
 * cancels it. Every other wallet event is ignored, and so are answers to requests nothing of this
 * player made. Duplicates are dropped by message id (inbox) and by the
 * route's state. Errors: retried with backoff, then dead-lettered; records that can never succeed
 * go to the DLT at once (see KafkaConsumerConfig).
 */
@Component
class WalletEventsListener {

    private static final Logger log = LoggerFactory.getLogger(WalletEventsListener.class);

    private final HandleWalletAnswerUseCase handleAnswer;
    private final ObjectMapper objectMapper;

    WalletEventsListener(HandleWalletAnswerUseCase handleAnswer, ObjectMapper objectMapper) {
        this.handleAnswer = handleAnswer;
        this.objectMapper = objectMapper;
    }

    @KafkaListener(topics = WalletEvents.WALLET_EVENTS_TOPIC)
    void onWalletEvent(ConsumerRecord<String, String> record) throws JsonProcessingException {
        EventEnvelope envelope = objectMapper.readValue(record.value(), EventEnvelope.class);
        String type = envelope.eventType();
        boolean debited = WalletEvents.WALLET_DEBITED.equals(type);
        if (!debited && !WalletEvents.WALLET_DEBIT_REJECTED.equals(type)) {
            return; // WalletOpened, WalletCredited (e.g. our refunds), …: not ours to handle
        }
        if (envelope.eventVersion() != 1) {
            throw new UnprocessableEventException("Unsupported " + type + " version " + envelope.eventVersion());
        }
        if (envelope.eventId() == null || envelope.payload() == null) {
            throw new UnprocessableEventException("Envelope without eventId or payload");
        }
        WalletAnswerV1 p = objectMapper.treeToValue(envelope.payload(), WalletAnswerV1.class);
        if (p.requestId() == null || p.playerId() == null) {
            throw new UnprocessableEventException(type + " needs requestId and playerId");
        }
        if (!debited && p.rejectionCode() == null) {
            throw new UnprocessableEventException(type + " needs a rejectionCode");
        }
        RequestId requestId = RequestId.of(p.requestId());
        PlayerId playerId = PlayerId.of(p.playerId());
        WalletAnswerCommand command = debited
                ? WalletAnswerCommand.debited(envelope.eventId(), requestId, playerId)
                : WalletAnswerCommand.rejected(envelope.eventId(), requestId, playerId,
                        new CancelReason(p.rejectionCode()));

        Outcome outcome = handleAnswer.handle(command);

        if (outcome == Outcome.REFUND_REQUESTED) {
            log.warn("{} {} for request {} of player {} arrived after its route, hub or audit was "
                    + "cancelled: money taken for nothing, refund requested (wallet.CreditRequested)",
                    type, envelope.eventId(), requestId, playerId);
        } else if (outcome != Outcome.UNKNOWN_REQUEST) {
            log.info("{} {} for request {} of player {}: {}", type, envelope.eventId(), requestId, playerId, outcome);
        }
    }
}
