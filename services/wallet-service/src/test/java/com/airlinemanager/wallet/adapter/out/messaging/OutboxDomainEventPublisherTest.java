package com.airlinemanager.wallet.adapter.out.messaging;

import com.airlinemanager.outbox.OutboxMessage;
import com.airlinemanager.wallet.domain.event.WalletCredited;
import com.airlinemanager.wallet.domain.event.WalletDebitRejected;
import com.airlinemanager.wallet.domain.event.WalletDebited;
import com.airlinemanager.wallet.domain.model.Currency;
import com.airlinemanager.wallet.domain.model.Money;
import com.airlinemanager.wallet.domain.model.PlayerId;
import com.airlinemanager.wallet.domain.model.Reason;
import com.airlinemanager.wallet.domain.model.RequestId;
import com.airlinemanager.wallet.domain.model.StartingBalances;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import static com.airlinemanager.wallet.domain.model.Currency.CASH;
import static com.airlinemanager.wallet.domain.model.Currency.CREDITS;
import static com.airlinemanager.wallet.domain.model.Currency.PRESTIGE;
import static com.airlinemanager.wallet.domain.model.Currency.RESEARCH_POINTS;
import static org.assertj.core.api.Assertions.assertThat;

/** The JSON of the published payloads: the contract listed in ARCHITECTURE.md section 7. */
class OutboxDomainEventPublisherTest {

    static final Instant T0 = Instant.parse("2026-12-11T04:14:51Z");
    static final Map<Currency, Money> BALANCES = StartingBalances.of(Map.of(
            CASH, 4_000_000L, CREDITS, 100L, PRESTIGE, 7L, RESEARCH_POINTS, 0L)).balances();

    final ObjectMapper mapper = new ObjectMapper();
    final PlayerId player = new PlayerId(UUID.randomUUID());
    final RequestId request = new RequestId(UUID.randomUUID());
    final Reason reason = new Reason("route.open");
    final Money amount = new Money(CASH, 1_000_000);

    JsonNode payload(OutboxMessage message) {
        return mapper.valueToTree(message.payload());
    }

    void assertCommonFields(OutboxMessage message, String eventType, UUID eventId) {
        assertThat(message.eventType()).isEqualTo(eventType);
        assertThat(message.eventVersion()).isEqualTo(1);
        assertThat(message.topic()).isEqualTo("wallet.wallet.events.v1");
        assertThat(message.aggregateType()).isEqualTo("Wallet");
        assertThat(message.aggregateId()).isEqualTo(player.toString());
        assertThat(message.id()).isEqualTo(eventId);
        assertThat(message.occurredAt()).isEqualTo(T0);
        JsonNode p = payload(message);
        assertThat(p.get("playerId").asText()).isEqualTo(player.toString());
        assertThat(p.get("requestId").asText()).isEqualTo(request.toString());
        assertThat(p.get("currency").asText()).isEqualTo("CASH");
        assertThat(p.get("amount").asLong()).isEqualTo(1_000_000);
        assertThat(p.get("reason").asText()).isEqualTo("route.open");
        assertThat(p.get("balances").size()).isEqualTo(4);
        assertThat(p.at("/balances/CASH").asLong()).isEqualTo(4_000_000);
        assertThat(p.at("/balances/PRESTIGE").asLong()).isEqualTo(7);
    }

    @Test
    void walletCreditedV1() {
        var event = new WalletCredited(UUID.randomUUID(), T0, player, request, amount, reason, BALANCES);

        OutboxMessage message = OutboxDomainEventPublisher.toOutboxMessage(event);

        assertCommonFields(message, "wallet.WalletCredited", event.eventId());
        assertThat(payload(message).has("rejectionCode")).isFalse();
    }

    @Test
    void walletDebitedV1() {
        var event = new WalletDebited(UUID.randomUUID(), T0, player, request, amount, reason, BALANCES);

        assertCommonFields(OutboxDomainEventPublisher.toOutboxMessage(event), "wallet.WalletDebited", event.eventId());
    }

    @Test
    void walletDebitRejectedV1() {
        var event = new WalletDebitRejected(UUID.randomUUID(), T0, player, request, amount, reason, BALANCES,
                WalletDebitRejected.INSUFFICIENT_FUNDS);

        OutboxMessage message = OutboxDomainEventPublisher.toOutboxMessage(event);

        assertCommonFields(message, "wallet.WalletDebitRejected", event.eventId());
        assertThat(payload(message).get("rejectionCode").asText()).isEqualTo("wallet.insufficient_funds");
    }
}
