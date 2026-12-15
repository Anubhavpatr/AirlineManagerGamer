package com.airlinemanager.fleet.contract.pact;

import au.com.dius.pact.provider.MessageAndMetadata;
import au.com.dius.pact.provider.PactVerifyProvider;
import au.com.dius.pact.provider.junit5.MessageTestTarget;
import au.com.dius.pact.provider.junit5.PactVerificationContext;
import au.com.dius.pact.provider.junit5.PactVerificationInvocationContextProvider;
import au.com.dius.pact.provider.junitsupport.Provider;
import au.com.dius.pact.provider.junitsupport.filter.InteractionFilter;
import au.com.dius.pact.provider.junitsupport.loader.PactFilter;
import au.com.dius.pact.provider.junitsupport.loader.PactFolder;
import com.airlinemanager.contracttesting.PactDirs;
import com.airlinemanager.contracttesting.WireEnvelopes;
import com.airlinemanager.fleet.domain.event.*;
import com.airlinemanager.fleet.domain.model.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.TestTemplate;
import org.junit.jupiter.api.extension.ExtendWith;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Provider verification of fleet-service's messages (round 9 brief P-c): for each interaction a consumer pact
 * names, the real domain event, mapped by the real {@code OutboxDomainEventPublisher} and enveloped as the outbox
 * relay does ({@link WireEnvelopes}).
 */
@Tag("pact-provider")
@Provider("fleet-service")
@PactFolder(PactDirs.FROM_SERVICE)
@PactFilter(value = "Asynchronous/Messages", filter = InteractionFilter.ByInteractionType.class)
class FleetMessagePactProviderTest {

    static final WireEnvelopes WIRE = WireEnvelopes.of("fleet-service",
            "com.airlinemanager.fleet.adapter.out.messaging.OutboxDomainEventPublisher");
    static final Instant AT = Instant.parse("2026-12-14T10:00:00.123456Z");
    static final String PLAYER_ID = "55555555-6666-7777-8888-999999999999";
    static final String REQUEST_ID = "66666666-7777-8888-9999-aaaaaaaaaaaa";
    static final PlayerId PLAYER = PlayerId.of(PLAYER_ID);
    static final RequestId REQUEST = RequestId.of(REQUEST_ID);
    static final Money AMOUNT = Money.cash(125_000);

    @BeforeEach
    void target(PactVerificationContext context) {
        context.setTarget(new MessageTestTarget());
    }

    @TestTemplate
    @ExtendWith(PactVerificationInvocationContextProvider.class)
    void verify(PactVerificationContext context) {
        context.verifyInteraction();
    }

    static UUID id() {
        return UUID.randomUUID();
    }

    // wallet-service: money requests (one interaction per reason)

    @PactVerifyProvider("wallet.DebitRequested v1: aircraft.purchase in CASH")
    MessageAndMetadata aircraftPurchase() {
        return WIRE.message(new AircraftPaymentRequested(id(), AT, AircraftId.newId(), PLAYER, REQUEST, AMOUNT));
    }

    @PactVerifyProvider("wallet.DebitRequested v1: aircraft.check_a in CASH")
    MessageAndMetadata checkA() {
        return WIRE.message(new MaintenanceCheckRequested(id(), AT, AircraftId.newId(), PLAYER, CheckType.A, REQUEST,
                AMOUNT));
    }

    @PactVerifyProvider("wallet.DebitRequested v1: aircraft.check_d in CASH")
    MessageAndMetadata checkD() {
        return WIRE.message(new MaintenanceCheckRequested(id(), AT, AircraftId.newId(), PLAYER, CheckType.D, REQUEST,
                AMOUNT));
    }

    @PactVerifyProvider("wallet.CreditRequested v1: aircraft.sale in CASH")
    MessageAndMetadata aircraftSale() {
        return WIRE.message(new AircraftSaleCreditRequested(id(), AT, AircraftId.newId(), PLAYER, REQUEST, AMOUNT));
    }

    @PactVerifyProvider("wallet.CreditRequested v1: aircraft.refund in CASH")
    MessageAndMetadata aircraftRefund() {
        return WIRE.message(new AircraftRefundRequested(id(), AT, AircraftId.newId(), PLAYER, REQUEST, AMOUNT,
                RequestId.newId()));
    }

    // operations-service and home-view-service: aircraft events

    static final PlayerId FLEET_PLAYER = PlayerId.of("cccccccc-dddd-eeee-ffff-000000000000");
    static final AircraftId AIRCRAFT = AircraftId.of("dddddddd-eeee-ffff-0000-111111111111");
    static final RouteId ROUTE = RouteId.of("aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee");
    static final AircraftModelId MODEL = new AircraftModelId("MR-170");
    static final Registration REGISTRATION = new Registration("AM-K7Q2");

    static MessageAndMetadata assigned() {
        return WIRE.message(new AircraftAssigned(id(), AT, AIRCRAFT, FLEET_PLAYER, ROUTE, 2, List.of(480, 5520),
                new CabinLayout(150, 20, 0), 850, 900, 5837));
    }

    @PactVerifyProvider("fleet.AircraftAssigned v1")
    MessageAndMetadata aircraftAssigned() {
        return assigned();
    }

    @PactVerifyProvider("fleet.AircraftAssigned v1: full supply fields")
    MessageAndMetadata aircraftAssignedWithSupply() {
        return assigned();
    }

    /** No current AircraftAssigned lacks a supply field (round 7 made them all mandatory): the full event passes. */
    @PactVerifyProvider("fleet.AircraftAssigned v1: a field missing")
    MessageAndMetadata aircraftAssignedWithoutSupply() {
        return assigned();
    }

    /** Round 13 (ADR 0045): a 60 t freighter, no seats. Read by cargo-service and operations-service. */
    @PactVerifyProvider("fleet.AircraftAssigned v1: freighter")
    MessageAndMetadata freighterAssigned() {
        return WIRE.message(new AircraftAssigned(id(), AT, AIRCRAFT, FLEET_PLAYER, ROUTE, 2, List.of(480, 5520),
                new CabinLayout(0, 0, 0), 800, 1020, 5837, 60));
    }

    @PactVerifyProvider("fleet.AircraftUnassigned v1")
    MessageAndMetadata aircraftUnassigned() {
        return WIRE.message(new AircraftUnassigned(id(), AT, AIRCRAFT, FLEET_PLAYER, ROUTE, UnassignReason.PLAYER));
    }

    @PactVerifyProvider("fleet.AircraftDeliveryScheduled v1")
    MessageAndMetadata aircraftDeliveryScheduled() {
        return WIRE.message(new AircraftDeliveryScheduled(id(), AT, AIRCRAFT, FLEET_PLAYER, MODEL, REGISTRATION,
                Instant.parse("2026-12-15T10:00:00Z")));
    }

    @PactVerifyProvider("fleet.AircraftDelivered v1")
    MessageAndMetadata aircraftDelivered() {
        return WIRE.message(new AircraftDelivered(id(), AT, AIRCRAFT, FLEET_PLAYER, MODEL, "MR 170", REGISTRATION,
                new CabinLayout(150, 20, 0)));
    }

    @PactVerifyProvider("fleet.AircraftSold v1")
    MessageAndMetadata aircraftSold() {
        return WIRE.message(new AircraftSold(id(), AT, AIRCRAFT, FLEET_PLAYER, MODEL, REGISTRATION,
                Money.cash(4_000_000), REQUEST));
    }
}
