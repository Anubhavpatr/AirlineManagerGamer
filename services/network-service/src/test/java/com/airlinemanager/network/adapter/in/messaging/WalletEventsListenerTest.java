package com.airlinemanager.network.adapter.in.messaging;

import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.network.application.port.in.HandleWalletAnswerUseCase;
import com.airlinemanager.network.application.port.in.WalletAnswerCommand;
import com.airlinemanager.network.domain.model.CancelReason;
import com.airlinemanager.network.domain.model.PlayerId;
import com.airlinemanager.network.domain.model.RequestId;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** The listener's parsing and filtering, without Kafka or Spring. */
class WalletEventsListenerTest {

    final ObjectMapper mapper = JsonMapper.builder().findAndAddModules().build();
    final List<WalletAnswerCommand> answers = new ArrayList<>();
    final HandleWalletAnswerUseCase handle = c -> {
        answers.add(c);
        return HandleWalletAnswerUseCase.Outcome.OPENED;
    };
    final WalletEventsListener listener = new WalletEventsListener(handle, mapper);

    final UUID eventId = UUID.randomUUID();
    final String playerId = UUID.randomUUID().toString();
    final String requestId = UUID.randomUUID().toString();

    static String envelope(UUID eventId, String type, int version, String playerId, String payload) {
        return """
                {"eventId":"%s","eventType":"%s","eventVersion":%d,"aggregateType":"Wallet",
                 "aggregateId":"%s","occurredAt":"2026-12-11T04:14:51Z","producer":"wallet-service",
                 "futureField":"ignored","payload":%s}
                """.formatted(eventId, type, version, playerId, payload);
    }

    String payload(String rejectionCode) {
        return """
                {"playerId":"%s","requestId":"%s","currency":"CASH","amount":597900,"reason":"route.open",
                 "balances":{"CASH":4402100,"CREDITS":100,"PRESTIGE":0,"RESEARCH_POINTS":0}%s}
                """.formatted(playerId, requestId, rejectionCode == null ? "" : ",\"rejectionCode\":\"" + rejectionCode + "\"");
    }

    void receive(String value) throws JsonProcessingException {
        listener.onWalletEvent(new ConsumerRecord<>(WalletEvents.WALLET_EVENTS_TOPIC, 0, 0L, playerId, value));
    }

    @Test
    void walletDebitedBecomesADebitedAnswer() throws Exception {
        receive(envelope(eventId, "wallet.WalletDebited", 1, playerId, payload(null)));

        assertThat(answers).singleElement().isEqualTo(
                WalletAnswerCommand.debited(eventId, RequestId.of(requestId), PlayerId.of(playerId)));
    }

    @Test
    void walletDebitRejectedCarriesTheRejectionCode() throws Exception {
        receive(envelope(eventId, "wallet.WalletDebitRejected", 1, playerId, payload("wallet.insufficient_funds")));

        assertThat(answers).singleElement().isEqualTo(WalletAnswerCommand.rejected(eventId, RequestId.of(requestId),
                PlayerId.of(playerId), new CancelReason("wallet.insufficient_funds")));
    }

    @Test
    void otherWalletEventsAreIgnoredWhateverTheirShape() throws Exception {
        receive(envelope(eventId, "wallet.WalletOpened", 1, playerId, "{\"playerId\":\"" + playerId + "\"}"));
        receive(envelope(eventId, "wallet.WalletCredited", 1, playerId, payload(null)));
        receive(envelope(eventId, "wallet.SomethingNew", 7, playerId, "null"));

        assertThat(answers).isEmpty();
    }

    @Test
    void unprocessableAnswersAreRejectedWithoutCallingTheUseCase() {
        assertThatThrownBy(() -> receive("not json")).isInstanceOf(JsonProcessingException.class);
        assertThatThrownBy(() -> receive(envelope(eventId, "wallet.WalletDebited", 2, playerId, payload(null))))
                .isInstanceOf(UnprocessableEventException.class);
        assertThatThrownBy(() -> receive(envelope(eventId, "wallet.WalletDebited", 1, playerId, "{}")))
                .isInstanceOf(UnprocessableEventException.class);
        assertThatThrownBy(() -> receive(envelope(eventId, "wallet.WalletDebitRejected", 1, playerId, payload(null))))
                .isInstanceOf(UnprocessableEventException.class);
        assertThatThrownBy(() -> receive(envelope(eventId, "wallet.WalletDebited", 1, playerId,
                "{\"playerId\":\"" + playerId + "\",\"requestId\":\"nope\"}")))
                .isInstanceOf(InvariantViolationException.class);
        assertThat(answers).isEmpty();
    }
}
