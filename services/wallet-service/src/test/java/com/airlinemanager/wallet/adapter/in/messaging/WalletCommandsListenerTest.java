package com.airlinemanager.wallet.adapter.in.messaging;

import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.wallet.application.port.in.CreditWalletCommand;
import com.airlinemanager.wallet.application.port.in.CreditWalletUseCase;
import com.airlinemanager.wallet.application.port.in.DebitWalletCommand;
import com.airlinemanager.wallet.application.port.in.DebitWalletUseCase;
import com.airlinemanager.wallet.domain.model.Money;
import com.airlinemanager.wallet.domain.model.PlayerId;
import com.airlinemanager.wallet.domain.model.Reason;
import com.airlinemanager.wallet.domain.model.RequestId;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static com.airlinemanager.wallet.domain.model.Currency.CASH;
import static com.airlinemanager.wallet.domain.model.Currency.CREDITS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** The listener's parsing and validation, without Kafka or Spring. */
class WalletCommandsListenerTest {

    final ObjectMapper mapper = JsonMapper.builder().findAndAddModules().build();
    final List<CreditWalletCommand> credits = new ArrayList<>();
    final List<DebitWalletCommand> debits = new ArrayList<>();
    final CreditWalletUseCase creditWallet = c -> {
        credits.add(c);
        return CreditWalletUseCase.Outcome.CREDITED;
    };
    final DebitWalletUseCase debitWallet = c -> {
        debits.add(c);
        return DebitWalletUseCase.Outcome.REJECTED;
    };
    final WalletCommandsListener listener = new WalletCommandsListener(creditWallet, debitWallet, mapper);

    final UUID eventId = UUID.randomUUID();
    final String playerId = UUID.randomUUID().toString();
    final String requestId = UUID.randomUUID().toString();

    static String envelope(UUID eventId, String type, int version, String playerId, String payload) {
        return """
                {"eventId":"%s","eventType":"%s","eventVersion":%d,"aggregateType":"Wallet",
                 "aggregateId":"%s","occurredAt":"2026-12-11T04:14:51Z","producer":"network-service",
                 "futureField":"ignored","payload":%s}
                """.formatted(eventId, type, version, playerId, payload);
    }

    String payload(String currency, Object amount, String reason) {
        return """
                {"requestId":"%s","playerId":"%s","currency":%s,"amount":%s,"reason":%s,"routeId":"ignored"}
                """.formatted(requestId, playerId, json(currency), amount, json(reason));
    }

    static String json(String value) {
        return value == null ? "null" : "\"" + value + "\"";
    }

    void receive(String value) throws JsonProcessingException {
        listener.onCommand(new ConsumerRecord<>(WalletCommands.WALLET_COMMANDS_TOPIC, 0, 0L, playerId, value));
    }

    @Test
    void debitRequestedBecomesADebitCommand() throws Exception {
        receive(envelope(eventId, "wallet.DebitRequested", 1, playerId, payload("CASH", 1_000_000, "route.open")));

        assertThat(credits).isEmpty();
        assertThat(debits).singleElement().isEqualTo(new DebitWalletCommand(eventId, RequestId.of(requestId),
                PlayerId.of(playerId), new Money(CASH, 1_000_000), new Reason("route.open")));
    }

    @Test
    void creditRequestedBecomesACreditCommand() throws Exception {
        receive(envelope(eventId, "wallet.CreditRequested", 1, playerId, payload("CREDITS", 5, "reward.daily_login")));

        assertThat(debits).isEmpty();
        assertThat(credits).singleElement().isEqualTo(new CreditWalletCommand(eventId, RequestId.of(requestId),
                PlayerId.of(playerId), new Money(CREDITS, 5), new Reason("reward.daily_login")));
    }

    @Test
    void unknownCommandsAndVersionsAreUnprocessable() {
        assertThatThrownBy(() -> receive(envelope(eventId, "wallet.MoneyPrinted", 1, playerId,
                payload("CASH", 1, "route.open")))).isInstanceOf(UnprocessableEventException.class);
        assertThatThrownBy(() -> receive(envelope(eventId, "wallet.DebitRequested", 2, playerId,
                payload("CASH", 1, "route.open")))).isInstanceOf(UnprocessableEventException.class);
        assertThat(debits).isEmpty();
    }

    @Test
    void missingFieldsAndUnknownCurrenciesAreUnprocessable() {
        assertThatThrownBy(() -> receive(envelope(eventId, "wallet.DebitRequested", 1, playerId,
                payload("CASH", 1, null)))).isInstanceOf(UnprocessableEventException.class);
        assertThatThrownBy(() -> receive(envelope(eventId, "wallet.DebitRequested", 1, playerId,
                payload("CASH", null, "route.open")))).isInstanceOf(UnprocessableEventException.class);
        assertThatThrownBy(() -> receive(envelope(eventId, "wallet.DebitRequested", 1, playerId,
                payload("DOLLARS", 1, "route.open")))).isInstanceOf(UnprocessableEventException.class);
        assertThatThrownBy(() -> receive(envelope(null, "wallet.DebitRequested", 1, playerId,
                payload("CASH", 1, "route.open")).replace("\"null\"", "null")))
                .isInstanceOf(UnprocessableEventException.class);
        assertThat(debits).isEmpty();
    }

    @Test
    void invalidValuesAreInvariantViolations() {
        assertThatThrownBy(() -> receive(envelope(eventId, "wallet.DebitRequested", 1, playerId,
                payload("CASH", -5, "route.open")))).isInstanceOf(InvariantViolationException.class);
        assertThatThrownBy(() -> receive(envelope(eventId, "wallet.DebitRequested", 1, playerId,
                payload("CASH", 5, "Route Open")))).isInstanceOf(InvariantViolationException.class);
        assertThatThrownBy(() -> receive(envelope(eventId, "wallet.DebitRequested", 1, playerId,
                payload("CASH", 5, "route.open").replace(requestId, "not-a-uuid"))))
                .isInstanceOf(InvariantViolationException.class);
        assertThat(debits).isEmpty();
    }

    @Test
    void malformedJsonIsAJsonError() {
        assertThatThrownBy(() -> receive("this is not json")).isInstanceOf(JsonProcessingException.class);
    }
}
