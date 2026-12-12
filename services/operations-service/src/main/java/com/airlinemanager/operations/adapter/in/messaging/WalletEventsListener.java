package com.airlinemanager.operations.adapter.in.messaging;

import com.airlinemanager.operations.application.port.in.HandleWalletAnswerUseCase;
import com.airlinemanager.operations.application.port.in.WalletAnswerCommand;
import com.airlinemanager.operations.domain.model.PlayerId;
import com.airlinemanager.operations.domain.model.RequestId;
import com.airlinemanager.outbox.EventEnvelope;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.core.JsonProcessingException;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import java.util.Map;

import static com.airlinemanager.operations.adapter.in.messaging.EnvelopeReader.required;

/**
 * The wallet's answers to this service's requests: a day's credit or debit, a study's fee. Answers to
 * other askers' requests are ignored (unknown request id), as are other wallet events.
 */
@Component
class WalletEventsListener {

    private static final Logger log = LoggerFactory.getLogger(WalletEventsListener.class);
    private static final Map<String, WalletAnswerCommand.Kind> KINDS = Map.of(
            ConsumedTopics.WALLET_CREDITED, WalletAnswerCommand.Kind.CREDITED,
            ConsumedTopics.WALLET_DEBITED, WalletAnswerCommand.Kind.DEBITED,
            ConsumedTopics.WALLET_DEBIT_REJECTED, WalletAnswerCommand.Kind.DEBIT_REJECTED);

    /** Our reading of the wallet answers v1: only what correlates them. {@code rejectionCode}: rejections only. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record WalletAnswerV1(String playerId, String requestId, String rejectionCode) {
    }

    private final HandleWalletAnswerUseCase handleAnswer;
    private final EnvelopeReader reader;

    WalletEventsListener(HandleWalletAnswerUseCase handleAnswer, EnvelopeReader reader) {
        this.handleAnswer = handleAnswer;
        this.reader = reader;
    }

    @KafkaListener(id = "operations-wallet-events", idIsGroup = false, topics = ConsumedTopics.WALLET_EVENTS)
    void onWalletEvent(ConsumerRecord<String, String> record) throws JsonProcessingException {
        EventEnvelope envelope = reader.read(record.value(), KINDS.keySet());
        if (envelope == null) {
            return;
        }
        WalletAnswerCommand.Kind kind = KINDS.get(envelope.eventType());
        WalletAnswerV1 p = reader.payload(envelope, WalletAnswerV1.class);
        if (kind == WalletAnswerCommand.Kind.DEBIT_REJECTED && p.rejectionCode() == null) {
            throw new UnprocessableEventException(envelope.eventType() + " needs a rejectionCode");
        }
        RequestId requestId = RequestId.of(required(p.requestId(), envelope.eventType() + ".requestId"));
        PlayerId playerId = PlayerId.of(required(p.playerId(), envelope.eventType() + ".playerId"));
        var outcome = handleAnswer.handle(new WalletAnswerCommand(envelope.eventId(), kind, requestId, playerId,
                p.rejectionCode()));
        if (outcome == HandleWalletAnswerUseCase.Outcome.REFUND_REQUESTED) {
            log.warn("{} {} for request {} of player {} arrived after its study was cancelled: refund requested",
                    envelope.eventType(), envelope.eventId(), requestId, playerId);
        } else if (outcome != HandleWalletAnswerUseCase.Outcome.UNKNOWN_REQUEST) {
            log.info("{} {} for request {} of player {}: {}", envelope.eventType(), envelope.eventId(), requestId,
                    playerId, outcome);
        }
    }
}
