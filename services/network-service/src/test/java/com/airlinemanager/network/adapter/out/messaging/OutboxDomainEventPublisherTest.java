package com.airlinemanager.network.adapter.out.messaging;

import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.network.domain.event.AuditPaymentRequested;
import com.airlinemanager.network.domain.event.AuditRefundRequested;
import com.airlinemanager.network.domain.event.HubOpened;
import com.airlinemanager.network.domain.event.HubPaymentRequested;
import com.airlinemanager.network.domain.event.HubPurchaseCancelled;
import com.airlinemanager.network.domain.event.HubRefundRequested;
import com.airlinemanager.network.domain.event.RouteClosed;
import com.airlinemanager.network.domain.event.RouteOpened;
import com.airlinemanager.network.domain.event.RouteOpeningCancelled;
import com.airlinemanager.network.domain.event.RouteOpeningRequested;
import com.airlinemanager.network.domain.event.RoutePaymentRequested;
import com.airlinemanager.network.domain.event.RouteRefundRequested;
import com.airlinemanager.network.domain.model.AuditId;
import com.airlinemanager.network.domain.model.CancelReason;
import com.airlinemanager.network.domain.model.HubId;
import com.airlinemanager.network.domain.model.MarketSize;
import com.airlinemanager.network.domain.model.Money;
import com.airlinemanager.network.domain.model.PlayerId;
import com.airlinemanager.network.domain.model.RequestId;
import com.airlinemanager.network.domain.model.RouteId;
import com.airlinemanager.network.domain.model.RouteMarketSizes;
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

/** The frozen integration contract (ADR 0008, ADR 0015): event types, topics, keys and payload JSON. */
class OutboxDomainEventPublisherTest {

    final ObjectMapper mapper = new ObjectMapper();
    final UUID eventId = UUID.randomUUID();
    final Instant at = Instant.parse("2026-12-11T10:00:00Z");
    final RouteId routeId = RouteId.newId();
    final PlayerId playerId = new PlayerId(UUID.randomUUID());
    final RequestId requestId = RequestId.newId();
    final HubId hubId = HubId.newId();
    final AuditId auditId = AuditId.newId();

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
        OutboxMessage m = map(new RouteOpeningRequested(eventId, at, routeId, playerId, hubId, DXB.iata(), LHR.iata(),
                Money.cash(179_370), Money.cash(597_900), 70, requestId));

        assertRouteEvent(m, "network.RouteOpeningRequested");
        JsonNode p = payload(m);
        assertThat(p.size()).isEqualTo(9);
        assertThat(p.get("hubId").asText()).isEqualTo(hubId.toString());
        assertThat(p.get("grossCost").asLong()).isEqualTo(597_900);
        assertThat(p.get("discountPercent").asInt()).isEqualTo(70);
        assertThat(p.get("routeId").asText()).isEqualTo(routeId.toString());
        assertThat(p.get("playerId").asText()).isEqualTo(playerId.toString());
        assertThat(p.get("from").asText()).isEqualTo("DXB");
        assertThat(p.get("to").asText()).isEqualTo("LHR");
        assertThat(p.get("cost").asLong()).isEqualTo(179_370);
        assertThat(p.get("requestId").asText()).isEqualTo(requestId.toString());
    }

    @Test
    void routeOpened() {
        OutboxMessage m = map(new RouteOpened(eventId, at, routeId, playerId, hubId, DXB, LHR, 5_479,
                new RouteMarketSizes(new MarketSize(10), new MarketSize(9))));

        assertRouteEvent(m, "network.RouteOpened");
        JsonNode p = payload(m);
        assertThat(p.size()).isEqualTo(12);
        assertThat(p.get("hubId").asText()).isEqualTo(hubId.toString());
        assertThat(p.get("fromMarketSize").asInt()).isEqualTo(10); // ADR 0023, additive
        assertThat(p.get("toMarketSize").asInt()).isEqualTo(9);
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
    void routeOpenedOfARouteFromBeforeHubsHasANullHubId() {
        JsonNode p = payload(map(new RouteOpened(eventId, at, routeId, playerId, null, DXB, LHR, 5_479,
                RouteMarketSizes.UNKNOWN)));

        assertThat(p.has("hubId")).isTrue();
        assertThat(p.get("hubId").isNull()).isTrue();
    }

    /** ADR 0023: a route from before round 7 publishes no sizes; the v1 shape of round 6 is unchanged. */
    @Test
    void routeOpenedWithoutMarketSizesLeavesTheFieldsOut() {
        JsonNode p = payload(map(new RouteOpened(eventId, at, routeId, playerId, hubId, DXB, LHR, 5_479,
                new RouteMarketSizes(null, new MarketSize(4)))));
        assertThat(p.size()).isEqualTo(11);
        assertThat(p.has("fromMarketSize")).isFalse();
        assertThat(p.get("toMarketSize").asInt()).isEqualTo(4);

        JsonNode old = payload(map(new RouteOpened(eventId, at, routeId, playerId, hubId, DXB, LHR, 5_479, null)));
        assertThat(old.size()).isEqualTo(10);
        assertThat(old.has("fromMarketSize")).isFalse();
        assertThat(old.has("toMarketSize")).isFalse();
    }

    /** The payload contract: a v1 reader accepts the JSON with and without the additive sizes. */
    @Test
    void routeOpenedPayloadReadsWithAndWithoutMarketSizes() throws Exception {
        String round6 = "{\"routeId\":\"r\",\"playerId\":\"p\",\"from\":\"DXB\",\"to\":\"LHR\",\"fromLat\":25.2,"
                + "\"fromLon\":55.3,\"toLat\":51.4,\"toLon\":-0.4,\"distanceKm\":5479,\"hubId\":null}";
        RouteOpenedPayloadV1 before = mapper.readValue(round6, RouteOpenedPayloadV1.class);
        assertThat(before.fromMarketSize()).isNull();
        assertThat(before.toMarketSize()).isNull();
        assertThat(before.distanceKm()).isEqualTo(5_479);

        String round7 = round6.replace("}", ",\"fromMarketSize\":10,\"toMarketSize\":9}");
        RouteOpenedPayloadV1 after = mapper.readValue(round7, RouteOpenedPayloadV1.class);
        assertThat(after.fromMarketSize()).isEqualTo(10);
        assertThat(after.toMarketSize()).isEqualTo(9);
        // Round trip: what we write is what a reader gets back.
        assertThat(mapper.readValue(mapper.writeValueAsString(after), RouteOpenedPayloadV1.class)).isEqualTo(after);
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

    // --- hubs (network.hub.events.v1) --------------------------------------------------------------

    void assertHubEvent(OutboxMessage m, String type) {
        assertThat(m.id()).isEqualTo(eventId);
        assertThat(m.eventType()).isEqualTo(type);
        assertThat(m.eventVersion()).isEqualTo(1);
        assertThat(m.topic()).isEqualTo("network.hub.events.v1");
        assertThat(m.aggregateType()).isEqualTo("Hub");
        assertThat(m.aggregateId()).isEqualTo(playerId.toString()); // Kafka key = playerId
        assertThat(m.occurredAt()).isEqualTo(at);
    }

    @Test
    void hubOpened() {
        OutboxMessage m = map(new HubOpened(eventId, at, hubId, playerId, DXB, 10, true, Money.cash(0)));

        assertHubEvent(m, "network.HubOpened");
        JsonNode p = payload(m);
        assertThat(p.size()).isEqualTo(8);
        assertThat(p.get("hubId").asText()).isEqualTo(hubId.toString());
        assertThat(p.get("playerId").asText()).isEqualTo(playerId.toString());
        assertThat(p.get("iata").asText()).isEqualTo("DXB");
        assertThat(p.get("latitude").asDouble()).isEqualTo(25.2528);
        assertThat(p.get("longitude").asDouble()).isEqualTo(55.3644);
        assertThat(p.get("runwayCategory").asInt()).isEqualTo(10);
        assertThat(p.get("free").asBoolean()).isTrue();
        assertThat(p.get("price").asLong()).isZero();
    }

    @Test
    void hubPurchaseCancelled() {
        OutboxMessage m = map(new HubPurchaseCancelled(eventId, at, hubId, playerId, LHR.iata(), CancelReason.TIMEOUT));

        assertHubEvent(m, "network.HubPurchaseCancelled");
        JsonNode p = payload(m);
        assertThat(p.size()).isEqualTo(4);
        assertThat(p.get("hubId").asText()).isEqualTo(hubId.toString());
        assertThat(p.get("playerId").asText()).isEqualTo(playerId.toString());
        assertThat(p.get("iata").asText()).isEqualTo("LHR");
        assertThat(p.get("reason").asText()).isEqualTo("network.payment_timeout");
    }

    // --- wallet requests of hubs and audits -------------------------------------------------------

    void assertWalletCommand(OutboxMessage m, String type, RequestId request, long amount, String reason) {
        assertThat(m.eventType()).isEqualTo(type);
        assertThat(m.eventVersion()).isEqualTo(1);
        assertThat(m.topic()).isEqualTo("wallet.wallet.commands.v1");
        assertThat(m.aggregateType()).isEqualTo("Wallet");
        assertThat(m.aggregateId()).isEqualTo(playerId.toString());
        JsonNode p = payload(m);
        assertThat(p.size()).isEqualTo(5);
        assertThat(p.get("requestId").asText()).isEqualTo(request.toString());
        assertThat(p.get("playerId").asText()).isEqualTo(playerId.toString());
        assertThat(p.get("currency").asText()).isEqualTo("CASH");
        assertThat(p.get("amount").asLong()).isEqualTo(amount);
        assertThat(p.get("reason").asText()).isEqualTo(reason);
    }

    @Test
    void hubPurchaseAndRefundAreWalletCommands() {
        assertWalletCommand(map(new HubPaymentRequested(eventId, at, hubId, playerId, requestId, Money.cash(1_350_000))),
                "wallet.DebitRequested", requestId, 1_350_000, "hub.purchase");
        RequestId refund = RequestId.newId();
        assertWalletCommand(map(new HubRefundRequested(eventId, at, hubId, playerId, refund, Money.cash(1_350_000))),
                "wallet.CreditRequested", refund, 1_350_000, "hub.refund");
    }

    @Test
    void auditFeeAndRefundAreWalletCommands() {
        assertWalletCommand(map(new AuditPaymentRequested(eventId, at, auditId, playerId, requestId, Money.cash(50_000))),
                "wallet.DebitRequested", requestId, 50_000, "route.audit");
        RequestId refund = RequestId.newId();
        assertWalletCommand(map(new AuditRefundRequested(eventId, at, auditId, playerId, refund, Money.cash(50_000))),
                "wallet.CreditRequested", refund, 50_000, "audit.refund");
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
