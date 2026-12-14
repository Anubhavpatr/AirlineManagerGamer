package com.airlinemanager.fleet.adapter.out.messaging;

import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.fleet.domain.event.AircraftOrderPaymentRequested;
import com.airlinemanager.fleet.domain.event.AircraftOrderRefundRequested;
import com.airlinemanager.fleet.domain.event.AircraftPaymentRequested;
import com.airlinemanager.fleet.domain.event.AircraftRefundRequested;
import com.airlinemanager.fleet.domain.model.AircraftId;
import com.airlinemanager.fleet.domain.model.AircraftOrderId;
import com.airlinemanager.fleet.domain.model.Money;
import com.airlinemanager.fleet.domain.model.RequestId;
import com.airlinemanager.outbox.OutboxMessage;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static com.airlinemanager.fleet.domain.Fixtures.PLAYER;
import static com.airlinemanager.fleet.domain.Fixtures.T0;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Round 11 brief F-d (ADR 0039): orders send the wallet exactly what one aircraft sends, so the existing wallet ←
 * fleet interactions {@code wallet.DebitRequested v1: aircraft.purchase in CASH} and
 * {@code wallet.CreditRequested v1: aircraft.refund in CASH} (verified by {@code FleetMessagePactProviderTest} from
 * the aircraft events) also cover them: same type, version, topic, aggregate, key and payload.
 */
class OrderMessagesTest {

    final UUID eventId = UUID.randomUUID();
    final RequestId request = RequestId.newId();
    final RequestId refund = RequestId.newId();
    final Money total = Money.cash(3_492_000);

    static OutboxMessage map(DomainEvent event) {
        return OutboxDomainEventPublisher.toOutboxMessage(event).orElseThrow();
    }

    @Test
    void theOrderDebitIsTheAircraftPurchaseCommand() {
        OutboxMessage order = map(new AircraftOrderPaymentRequested(eventId, T0, AircraftOrderId.newId(), PLAYER,
                request, total));
        OutboxMessage aircraft = map(new AircraftPaymentRequested(eventId, T0, AircraftId.newId(), PLAYER, request,
                total));

        assertThat(order).isEqualTo(aircraft);
        assertThat(order.eventType()).isEqualTo("wallet.DebitRequested");
        assertThat(order.topic()).isEqualTo("wallet.wallet.commands.v1");
        assertThat(order.payload()).isEqualTo(new MoneyRequestPayloadV1(request.toString(), PLAYER.toString(), "CASH",
                3_492_000, "aircraft.purchase"));
    }

    @Test
    void theLateDebitRefundIsTheAircraftRefundCommand() {
        OutboxMessage order = map(new AircraftOrderRefundRequested(eventId, T0, AircraftOrderId.newId(), PLAYER,
                refund, total, request));
        OutboxMessage aircraft = map(new AircraftRefundRequested(eventId, T0, AircraftId.newId(), PLAYER, refund,
                total, request));

        assertThat(order).isEqualTo(aircraft);
        assertThat(order.eventType()).isEqualTo("wallet.CreditRequested");
        assertThat(order.payload()).isEqualTo(new MoneyRequestPayloadV1(refund.toString(), PLAYER.toString(), "CASH",
                3_492_000, "aircraft.refund"));
    }
}
