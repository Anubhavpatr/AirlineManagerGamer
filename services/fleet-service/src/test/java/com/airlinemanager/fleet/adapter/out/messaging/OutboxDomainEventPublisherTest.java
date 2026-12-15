package com.airlinemanager.fleet.adapter.out.messaging;

import com.airlinemanager.fleet.domain.event.AircraftAssigned;
import com.airlinemanager.fleet.domain.event.AircraftDelivered;
import com.airlinemanager.fleet.domain.event.AircraftOrderCancelled;
import com.airlinemanager.fleet.domain.event.AircraftOrdered;
import com.airlinemanager.fleet.domain.event.AircraftPaymentRequested;
import com.airlinemanager.fleet.domain.event.AircraftRefundRequested;
import com.airlinemanager.fleet.domain.event.AircraftUnassigned;
import com.airlinemanager.fleet.domain.event.CabinConfigured;
import com.airlinemanager.fleet.domain.event.MaintenanceCheckCompleted;
import com.airlinemanager.fleet.domain.event.MaintenanceCheckRejected;
import com.airlinemanager.fleet.domain.event.MaintenanceCheckRequested;
import com.airlinemanager.fleet.domain.model.AircraftId;
import com.airlinemanager.fleet.domain.model.AircraftModelId;
import com.airlinemanager.fleet.domain.model.CabinLayout;
import com.airlinemanager.fleet.domain.model.CancelReason;
import com.airlinemanager.fleet.domain.model.CheckType;
import com.airlinemanager.fleet.domain.model.Money;
import com.airlinemanager.fleet.domain.model.Registration;
import com.airlinemanager.fleet.domain.model.RequestId;
import com.airlinemanager.fleet.domain.model.RouteId;
import com.airlinemanager.fleet.domain.model.UnassignReason;
import com.airlinemanager.outbox.OutboxMessage;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static com.airlinemanager.fleet.domain.Fixtures.PLAYER;
import static com.airlinemanager.fleet.domain.Fixtures.T0;
import static org.assertj.core.api.Assertions.assertThat;

/** The integration contract: event types, versions, topics, keys and payloads (frozen in the brief). */
class OutboxDomainEventPublisherTest {

    final UUID eventId = UUID.randomUUID();
    final AircraftId aircraft = AircraftId.newId();
    final RequestId request = RequestId.newId();
    final RouteId route = new RouteId(UUID.randomUUID());

    static OutboxMessage map(Object event) {
        return OutboxDomainEventPublisher.toOutboxMessage((com.airlinemanager.domaincore.DomainEvent) event).orElseThrow();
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
    void fleetEventsMatchTheContract() {
        OutboxMessage ordered = map(new AircraftOrdered(eventId, T0, aircraft, PLAYER, new AircraftModelId("KS-40"),
                Money.cash(1_200_000), request));
        assertFleetEvent(ordered, "fleet.AircraftOrdered");
        assertThat(ordered.payload()).isEqualTo(new AircraftOrderedPayloadV1(aircraft.toString(), PLAYER.toString(),
                "KS-40", 1_200_000, request.toString()));

        OutboxMessage delivered = map(new AircraftDelivered(eventId, T0, aircraft, PLAYER, new AircraftModelId("KS-40"),
                "Kestrel 40", new Registration("AM-7Q2K"), new CabinLayout(30, 6, 0)));
        assertFleetEvent(delivered, "fleet.AircraftDelivered");
        assertThat(delivered.payload()).isEqualTo(new AircraftDeliveredPayloadV1(aircraft.toString(),
                PLAYER.toString(), "KS-40", "Kestrel 40", "AM-7Q2K", 30, 6, 0));

        OutboxMessage cancelled = map(new AircraftOrderCancelled(eventId, T0, aircraft, PLAYER,
                new CancelReason("wallet.insufficient_funds")));
        assertFleetEvent(cancelled, "fleet.AircraftOrderCancelled");
        assertThat(cancelled.payload()).isEqualTo(new AircraftOrderCancelledPayloadV1(aircraft.toString(),
                PLAYER.toString(), "wallet.insufficient_funds"));

        OutboxMessage assigned = map(new AircraftAssigned(eventId, T0, aircraft, PLAYER, route, 2,
                List.of(0, 5000), new CabinLayout(30, 6, 0), 520, 202, 350));
        assertFleetEvent(assigned, "fleet.AircraftAssigned");
        assertThat(assigned.payload()).isEqualTo(new AircraftAssignedPayloadV1(aircraft.toString(), PLAYER.toString(),
                route.toString(), 2, List.of(0, 5000), 30, 6, 0, 520, 202L, 350L, 0));
        assertThat(map(new AircraftAssigned(eventId, T0, aircraft, PLAYER, route, 2, List.of(0, 5000),
                new CabinLayout(0, 0, 0), 800, 900, 5000, 60)).payload())
                .as("a freighter").isEqualTo(new AircraftAssignedPayloadV1(aircraft.toString(), PLAYER.toString(),
                        route.toString(), 2, List.of(0, 5000), 0, 0, 0, 800, 900L, 5000L, 60));

        OutboxMessage unassigned = map(new AircraftUnassigned(eventId, T0, aircraft, PLAYER, route,
                UnassignReason.ROUTE_CLOSED));
        assertFleetEvent(unassigned, "fleet.AircraftUnassigned");
        assertThat(unassigned.payload()).isEqualTo(new AircraftUnassignedPayloadV1(aircraft.toString(),
                PLAYER.toString(), route.toString(), "route_closed"));

        OutboxMessage check = map(new MaintenanceCheckCompleted(eventId, T0, aircraft, PLAYER, CheckType.D));
        assertFleetEvent(check, "fleet.MaintenanceCheckCompleted");
        assertThat(check.payload()).isEqualTo(new MaintenanceCheckCompletedPayloadV1(aircraft.toString(),
                PLAYER.toString(), "D"));
    }

    /** ADR 0023: the payload contract, read as JSON with and without the round 7 fields. */
    @Test
    void aircraftAssignedPayloadWithAndWithoutTheRound7Fields() throws Exception {
        ObjectMapper mapper = new ObjectMapper();
        JsonNode json = mapper.valueToTree(map(new AircraftAssigned(eventId, T0, aircraft, PLAYER, route, 2,
                List.of(0, 5000), new CabinLayout(30, 6, 1), 520, 202, 350)).payload());
        assertThat(json.size()).isEqualTo(12);
        assertThat(json.get("cargoTonnes").asInt()).isZero();
        assertThat(json.get("economy").asInt()).isEqualTo(30);
        assertThat(json.get("business").asInt()).isEqualTo(6);
        assertThat(json.get("first").asInt()).isEqualTo(1);
        assertThat(json.get("cruiseKmh").asInt()).isEqualTo(520);
        assertThat(json.get("roundTripMinutes").asLong()).isEqualTo(202);
        assertThat(json.get("distanceKm").asLong()).isEqualTo(350);
        assertThat(json.get("weeklyRotations").asInt()).isEqualTo(2);
        assertThat(json.get("departures")).hasSize(2);

        String round6 = "{\"aircraftId\":\"a\",\"playerId\":\"p\",\"routeId\":\"r\",\"weeklyRotations\":1,"
                + "\"departures\":[0]}";
        AircraftAssignedPayloadV1 old = mapper.readValue(round6, AircraftAssignedPayloadV1.class);
        assertThat(old.departures()).containsExactly(0);
        assertThat(old.economy()).isNull();
        assertThat(old.cruiseKmh()).isNull();
        assertThat(old.roundTripMinutes()).isNull();
        assertThat(old.distanceKm()).isNull();
        assertThat(old.cargoTonnes()).isNull();
        AircraftAssignedPayloadV1 current = mapper.treeToValue(json, AircraftAssignedPayloadV1.class);
        assertThat(current.first()).isEqualTo(1);
        assertThat(mapper.readValue(mapper.writeValueAsString(current), AircraftAssignedPayloadV1.class))
                .isEqualTo(current);
    }

    @Test
    void moneyRequestsGoToTheWalletCommandTopic() {
        OutboxMessage purchase = map(new AircraftPaymentRequested(eventId, T0, aircraft, PLAYER, request,
                Money.cash(1_200_000)));
        assertThat(purchase.topic()).isEqualTo("wallet.wallet.commands.v1");
        assertThat(purchase.eventType()).isEqualTo("wallet.DebitRequested");
        assertThat(purchase.aggregateType()).isEqualTo("Wallet");
        assertThat(purchase.aggregateId()).isEqualTo(PLAYER.toString());
        assertThat(purchase.payload()).isEqualTo(new MoneyRequestPayloadV1(request.toString(), PLAYER.toString(),
                "CASH", 1_200_000, "aircraft.purchase"));

        assertThat(map(new MaintenanceCheckRequested(eventId, T0, aircraft, PLAYER, CheckType.A, request,
                Money.cash(18_000))).payload()).isEqualTo(new MoneyRequestPayloadV1(request.toString(),
                PLAYER.toString(), "CASH", 18_000, "aircraft.check_a"));
        assertThat(map(new MaintenanceCheckRequested(eventId, T0, aircraft, PLAYER, CheckType.D, request,
                Money.cash(120_000))).payload()).extracting("reason").isEqualTo("aircraft.check_d");

        RequestId refund = RequestId.newId();
        OutboxMessage credit = map(new AircraftRefundRequested(eventId, T0, aircraft, PLAYER, refund,
                Money.cash(1_200_000), request));
        assertThat(credit.eventType()).isEqualTo("wallet.CreditRequested");
        assertThat(credit.payload()).isEqualTo(new MoneyRequestPayloadV1(refund.toString(), PLAYER.toString(),
                "CASH", 1_200_000, "aircraft.refund"));
    }

    @Test
    void internalEventsAreNotPublished() {
        assertThat(OutboxDomainEventPublisher.toOutboxMessage(new CabinConfigured(eventId, T0, aircraft, PLAYER,
                new CabinLayout(1, 0, 0)))).isEmpty();
        assertThat(OutboxDomainEventPublisher.toOutboxMessage(new MaintenanceCheckRejected(eventId, T0, aircraft,
                PLAYER, CheckType.A, new CancelReason("wallet.insufficient_funds")))).isEmpty();
    }
}
