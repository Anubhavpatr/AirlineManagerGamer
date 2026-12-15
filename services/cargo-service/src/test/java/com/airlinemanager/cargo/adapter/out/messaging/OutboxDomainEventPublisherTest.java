package com.airlinemanager.cargo.adapter.out.messaging;

import com.airlinemanager.cargo.domain.event.CargoLossRequested;
import com.airlinemanager.cargo.domain.event.CargoRevenueRequested;
import com.airlinemanager.cargo.domain.event.CargoServicesChanged;
import com.airlinemanager.cargo.domain.model.PlayerId;
import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.outbox.OutboxMessage;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Cargo's events and wallet commands on the wire (round 13 brief, C-c and C-d). */
class OutboxDomainEventPublisherTest {

    static final Instant AT = Instant.parse("2026-12-14T10:00:00Z");
    static final PlayerId PLAYER = PlayerId.of("11111111-2222-3333-4444-555555555555");
    static final LocalDate DAY = LocalDate.parse("2026-12-13");

    final UUID eventId = UUID.randomUUID();
    final UUID requestId = UUID.randomUUID();

    @Test
    void servicesChanged() {
        OutboxMessage m = OutboxDomainEventPublisher.toOutboxMessage(
                new CargoServicesChanged(eventId, AT, PLAYER, 100, AT));
        assertThat(m).isEqualTo(new OutboxMessage(eventId, "CargoServices", PLAYER.toString(),
                "cargo.CargoServicesChanged", 1, "cargo.services.events.v1",
                new CargoServicesChangedPayloadV1(PLAYER.toString(), 100, "2026-12-14T10:00:00Z"), AT));
    }

    @Test
    void aProfitIsACreditAndALossADebit() {
        OutboxMessage credit = OutboxDomainEventPublisher.toOutboxMessage(
                new CargoRevenueRequested(eventId, AT, PLAYER, requestId, DAY, 56_304));
        assertThat(credit).isEqualTo(new OutboxMessage(eventId, "Wallet", PLAYER.toString(),
                "wallet.CreditRequested", 1, "wallet.wallet.commands.v1", new MoneyRequestPayloadV1(
                requestId.toString(), PLAYER.toString(), "CASH", 56_304, "cargo.revenue"), AT));
        OutboxMessage debit = OutboxDomainEventPublisher.toOutboxMessage(
                new CargoLossRequested(eventId, AT, PLAYER, requestId, DAY, 16_776));
        assertThat(debit.eventType()).isEqualTo("wallet.DebitRequested");
        assertThat(debit.payload()).isEqualTo(new MoneyRequestPayloadV1(requestId.toString(), PLAYER.toString(),
                "CASH", 16_776, "cargo.loss"));
    }

    @Test
    void anUnknownEventIsAProgrammingError() {
        DomainEvent unknown = new DomainEvent() {
            @Override public UUID eventId() { return eventId; }
            @Override public Instant occurredAt() { return AT; }
        };
        assertThatThrownBy(() -> OutboxDomainEventPublisher.toOutboxMessage(unknown))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
