package com.airlinemanager.fleet.adapter.out.messaging;

import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.fleet.domain.event.AircraftDeliveryScheduled;
import com.airlinemanager.fleet.domain.event.AircraftSaleCreditRequested;
import com.airlinemanager.fleet.domain.event.AircraftSold;
import com.airlinemanager.fleet.domain.model.AircraftId;
import com.airlinemanager.fleet.domain.model.AircraftModelId;
import com.airlinemanager.fleet.domain.model.Money;
import com.airlinemanager.fleet.domain.model.Registration;
import com.airlinemanager.fleet.domain.model.RequestId;
import com.airlinemanager.outbox.OutboxMessage;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.UUID;

import static com.airlinemanager.fleet.domain.Fixtures.PLAYER;
import static com.airlinemanager.fleet.domain.Fixtures.T0;
import static org.assertj.core.api.Assertions.assertThat;

/** The round 6 integration contract (ADR 0020, ARCHITECTURE.md section 7). */
class DeliveryAndSaleMessagesTest {

    final UUID eventId = UUID.randomUUID();
    final AircraftId aircraft = AircraftId.newId();
    final RequestId request = RequestId.newId();

    static OutboxMessage map(DomainEvent event) {
        return OutboxDomainEventPublisher.toOutboxMessage(event).orElseThrow();
    }

    void assertFleetEvent(OutboxMessage m, String type) {
        assertThat(m.id()).isEqualTo(eventId);
        assertThat(m.eventType()).isEqualTo(type);
        assertThat(m.eventVersion()).isEqualTo(1);
        assertThat(m.topic()).isEqualTo("fleet.aircraft.events.v1");
        assertThat(m.aggregateType()).isEqualTo("Aircraft");
        assertThat(m.aggregateId()).isEqualTo(PLAYER.toString());
        assertThat(m.occurredAt()).isEqualTo(T0);
    }

    @Test
    void deliveryScheduled() {
        Instant due = T0.plusSeconds(600);
        OutboxMessage m = map(new AircraftDeliveryScheduled(eventId, T0, aircraft, PLAYER,
                new AircraftModelId("KS-40"), new Registration("AM-7Q2K"), due));

        assertFleetEvent(m, "fleet.AircraftDeliveryScheduled");
        assertThat(m.payload()).isEqualTo(new AircraftDeliveryScheduledPayloadV1(aircraft.toString(),
                PLAYER.toString(), "KS-40", "AM-7Q2K", "2026-12-11T10:10:00Z"));
    }

    @Test
    void sold() {
        OutboxMessage m = map(new AircraftSold(eventId, T0, aircraft, PLAYER, new AircraftModelId("KS-40"),
                new Registration("AM-7Q2K"), Money.cash(960_000), request));

        assertFleetEvent(m, "fleet.AircraftSold");
        assertThat(m.payload()).isEqualTo(new AircraftSoldPayloadV1(aircraft.toString(), PLAYER.toString(), "KS-40",
                "AM-7Q2K", 960_000, request.toString()));
    }

    @Test
    void theSaleCreditIsAWalletCreditRequestLikeARefund() {
        OutboxMessage m = map(new AircraftSaleCreditRequested(eventId, T0, aircraft, PLAYER, request,
                Money.cash(960_000)));

        assertThat(m.id()).isEqualTo(eventId);
        assertThat(m.eventType()).isEqualTo("wallet.CreditRequested");
        assertThat(m.eventVersion()).isEqualTo(1);
        assertThat(m.topic()).isEqualTo("wallet.wallet.commands.v1");
        assertThat(m.aggregateType()).isEqualTo("Wallet");
        assertThat(m.aggregateId()).isEqualTo(PLAYER.toString());
        assertThat(m.payload()).isEqualTo(new MoneyRequestPayloadV1(request.toString(), PLAYER.toString(), "CASH",
                960_000, "aircraft.sale"));
    }
}
