package com.airlinemanager.network.adapter.out.messaging;

import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.network.domain.event.RouteClosed;
import com.airlinemanager.network.domain.event.RouteOpened;
import com.airlinemanager.network.domain.event.RouteOpeningCancelled;
import com.airlinemanager.network.domain.event.RouteOpeningRequested;
import com.airlinemanager.network.domain.event.RoutePaymentRequested;
import com.airlinemanager.network.domain.event.RouteRefundRequested;
import com.airlinemanager.network.domain.model.CancelReason;
import com.airlinemanager.network.domain.model.Money;
import com.airlinemanager.network.domain.model.PlayerId;
import com.airlinemanager.network.domain.model.RequestId;
import com.airlinemanager.network.domain.model.RouteId;
import com.airlinemanager.outbox.OutboxMessage;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.UUID;

import static com.airlinemanager.network.domain.Fixtures.DXB;
import static com.airlinemanager.network.domain.Fixtures.LHR;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** The frozen integration contract (ADR 0008): event types, topics, keys and payload JSON. */
class OutboxDomainEventPublisherTest {

    final ObjectMapper mapper = new ObjectMapper();
    final UUID eventId = UUID.randomUUID();
    final Instant at = Instant.parse("2026-12-11T10:00:00Z");
    final RouteId routeId = RouteId.newId();
    final PlayerId playerId = new PlayerId(UUID.randomUUID());
    final RequestId requestId = RequestId.newId();

    OutboxMessage map(DomainEvent event) {
        return OutboxDomainEventPublisher.toOutboxMessage(event);
    }

    JsonNode payload(OutboxMessage message) {
        return mapper.valueToTree(message.payload());
    }

    void assertRouteEvent(OutboxMessage m, String type) {
        assertThat(m.id()).isEqualTo(eventId);
        assertThat(m.eventType()).isEqualTo(type);
        assertThat(m.eventVersion()).isEqualTo(1);
        assertThat(m.topic()).isEqualTo("network.route.events.v1");
        assertThat(m.aggregateType()).isEqualTo("Route");
        assertThat(m.aggregateId()).isEqualTo(playerId.toString()); // Kafka key = playerId
        assertThat(m.occurredAt()).isEqualTo(at);
    }

    @Test
    void routeOpeningRequested() {
        OutboxMessage m = map(new RouteOpeningRequested(eventId, at, routeId, playerId, DXB.iata(), LHR.iata(),
                Money.cash(597_900), requestId));

        assertRouteEvent(m, "network.RouteOpeningRequested");
        JsonNode p = payload(m);
        assertThat(p.size()).isEqualTo(6);
        assertThat(p.get("routeId").asText()).isEqualTo(routeId.toString());
        assertThat(p.get("playerId").asText()).isEqualTo(playerId.toString());
        assertThat(p.get("from").asText()).isEqualTo("DXB");
        assertThat(p.get("to").asText()).isEqualTo("LHR");
        assertThat(p.get("cost").asLong()).isEqualTo(597_900);
        assertThat(p.get("requestId").asText()).isEqualTo(requestId.toString());
    }

    @Test
    void routeOpened() {
        OutboxMessage m = map(new RouteOpened(eventId, at, routeId, playerId, DXB, LHR, 5_479));

        assertRouteEvent(m, "network.RouteOpened");
        JsonNode p = payload(m);
        assertThat(p.size()).isEqualTo(9);
        assertThat(p.get("from").asText()).isEqualTo("DXB");
        assertThat(p.get("to").asText()).isEqualTo("LHR");
        assertThat(p.get("fromLat").asDouble()).isEqualTo(25.2528);
        assertThat(p.get("fromLon").asDouble()).isEqualTo(55.3644);
        assertThat(p.get("toLat").asDouble()).isEqualTo(51.47);
        assertThat(p.get("toLon").asDouble()).isEqualTo(-0.4543);
        assertThat(p.get("distanceKm").asLong()).isEqualTo(5_479);
        assertThat(p.get("routeId").asText()).isEqualTo(routeId.toString());
        assertThat(p.get("playerId").asText()).isEqualTo(playerId.toString());
    }

    @Test
    void routeOpeningCancelled() {
        OutboxMessage m = map(new RouteOpeningCancelled(eventId, at, routeId, playerId, CancelReason.TIMEOUT));

        assertRouteEvent(m, "network.RouteOpeningCancelled");
        JsonNode p = payload(m);
        assertThat(p.size()).isEqualTo(3);
        assertThat(p.get("reason").asText()).isEqualTo("network.payment_timeout");
    }

    @Test
    void routeClosed() {
        OutboxMessage m = map(new RouteClosed(eventId, at, routeId, playerId));

        assertRouteEvent(m, "network.RouteClosed");
        JsonNode p = payload(m);
        assertThat(p.size()).isEqualTo(2);
        assertThat(p.get("routeId").asText()).isEqualTo(routeId.toString());
        assertThat(p.get("playerId").asText()).isEqualTo(playerId.toString());
    }

    @Test
    void paymentRequestIsAWalletDebitCommand() {
        OutboxMessage m = map(new RoutePaymentRequested(eventId, at, routeId, playerId, requestId, Money.cash(597_900)));

        assertThat(m.eventType()).isEqualTo("wallet.DebitRequested");
        assertThat(m.eventVersion()).isEqualTo(1);
        assertThat(m.topic()).isEqualTo("wallet.wallet.commands.v1");
        assertThat(m.aggregateType()).isEqualTo("Wallet");
        assertThat(m.aggregateId()).isEqualTo(playerId.toString());
        JsonNode p = payload(m);
        assertThat(p.size()).isEqualTo(5);
        assertThat(p.get("requestId").asText()).isEqualTo(requestId.toString());
        assertThat(p.get("playerId").asText()).isEqualTo(playerId.toString());
        assertThat(p.get("currency").asText()).isEqualTo("CASH");
        assertThat(p.get("amount").asLong()).isEqualTo(597_900);
        assertThat(p.get("reason").asText()).isEqualTo("route.open");
    }

    @Test
    void refundRequestIsAWalletCreditCommand() {
        RequestId refund = RequestId.newId();
        OutboxMessage m = map(new RouteRefundRequested(eventId, at, routeId, playerId, refund, Money.cash(597_900)));

        assertThat(m.eventType()).isEqualTo("wallet.CreditRequested");
        assertThat(m.topic()).isEqualTo("wallet.wallet.commands.v1");
        assertThat(m.aggregateId()).isEqualTo(playerId.toString());
        JsonNode p = payload(m);
        assertThat(p.get("requestId").asText()).isEqualTo(refund.toString());
        assertThat(p.get("amount").asLong()).isEqualTo(597_900);
        assertThat(p.get("reason").asText()).isEqualTo("route.refund");
    }

    @Test
    void unknownEventsAreABug() {
        DomainEvent unknown = new DomainEvent() {
            public UUID eventId() { return eventId; }
            public Instant occurredAt() { return at; }
        };
        assertThatThrownBy(() -> map(unknown)).isInstanceOf(IllegalArgumentException.class);
    }
}
