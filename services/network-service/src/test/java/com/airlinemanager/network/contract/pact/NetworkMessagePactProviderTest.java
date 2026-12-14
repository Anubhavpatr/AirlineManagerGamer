package com.airlinemanager.network.contract.pact;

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
import com.airlinemanager.network.domain.event.*;
import com.airlinemanager.network.domain.model.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.TestTemplate;
import org.junit.jupiter.api.extension.ExtendWith;

import java.time.Instant;
import java.util.UUID;

/**
 * Provider verification of network-service's messages (round 9 brief P-c): for each interaction a consumer pact
 * names, the real domain event, mapped by the real {@code OutboxDomainEventPublisher} and enveloped as the outbox
 * relay does ({@link WireEnvelopes}).
 */
@Tag("pact-provider")
@Provider("network-service")
@PactFolder(PactDirs.FROM_SERVICE)
@PactFilter(value = "Asynchronous/Messages", filter = InteractionFilter.ByInteractionType.class)
class NetworkMessagePactProviderTest {

    static final WireEnvelopes WIRE = WireEnvelopes.of("network-service",
            "com.airlinemanager.network.adapter.out.messaging.OutboxDomainEventPublisher");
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

    @PactVerifyProvider("wallet.DebitRequested v1: route.open in CASH")
    MessageAndMetadata routeOpen() {
        return WIRE.message(new RoutePaymentRequested(id(), AT, RouteId.newId(), PLAYER, REQUEST, AMOUNT));
    }

    @PactVerifyProvider("wallet.CreditRequested v1: route.refund in CASH")
    MessageAndMetadata routeRefund() {
        return WIRE.message(new RouteRefundRequested(id(), AT, RouteId.newId(), PLAYER, REQUEST, AMOUNT));
    }

    @PactVerifyProvider("wallet.DebitRequested v1: hub.purchase in CASH")
    MessageAndMetadata hubPurchase() {
        return WIRE.message(new HubPaymentRequested(id(), AT, HubId.newId(), PLAYER, REQUEST, AMOUNT));
    }

    @PactVerifyProvider("wallet.CreditRequested v1: hub.refund in CASH")
    MessageAndMetadata hubRefund() {
        return WIRE.message(new HubRefundRequested(id(), AT, HubId.newId(), PLAYER, REQUEST, AMOUNT));
    }

    @PactVerifyProvider("wallet.DebitRequested v1: route.audit in CASH")
    MessageAndMetadata routeAudit() {
        return WIRE.message(new AuditPaymentRequested(id(), AT, AuditId.newId(), PLAYER, REQUEST, AMOUNT));
    }

    @PactVerifyProvider("wallet.CreditRequested v1: audit.refund in CASH")
    MessageAndMetadata auditRefund() {
        return WIRE.message(new AuditRefundRequested(id(), AT, AuditId.newId(), PLAYER, REQUEST, AMOUNT));
    }

    // fleet, operations, home-view: route and hub events

    static final RouteId ROUTE = RouteId.of("aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee");
    static final HubId HUB = HubId.of("bbbbbbbb-cccc-dddd-eeee-ffffffffffff");
    static final PlayerId ROUTE_PLAYER = PlayerId.of("99999999-aaaa-bbbb-cccc-dddddddddddd");
    static final AirportRef CDG = new AirportRef(Iata.parse("CDG"), new Coordinates(49.0097, 2.5479));
    static final AirportRef JFK = new AirportRef(Iata.parse("JFK"), new Coordinates(40.6413, -73.7781));
    static final RouteMarketSizes SIZES = new RouteMarketSizes(new MarketSize(9), new MarketSize(10));

    static MessageAndMetadata routeOpened(HubId hub, RouteMarketSizes sizes) {
        return WIRE.message(new RouteOpened(id(), AT, ROUTE, ROUTE_PLAYER, hub, CDG, JFK, 5837, sizes));
    }

    @PactVerifyProvider("network.RouteOpened v1")
    MessageAndMetadata routeOpened() {
        return routeOpened(HUB, SIZES);
    }

    @PactVerifyProvider("network.RouteOpened v1: with market sizes")
    MessageAndMetadata routeOpenedWithMarketSizes() {
        return routeOpened(HUB, SIZES);
    }

    @PactVerifyProvider("network.RouteOpened v1: without market sizes")
    MessageAndMetadata routeOpenedWithoutMarketSizes() {
        return routeOpened(HUB, RouteMarketSizes.UNKNOWN);
    }

    @PactVerifyProvider("network.RouteOpened v1: hubId null")
    MessageAndMetadata routeOpenedWithoutHub() {
        return routeOpened(null, SIZES);
    }

    @PactVerifyProvider("network.RouteClosed v1")
    MessageAndMetadata routeClosed() {
        return WIRE.message(new RouteClosed(id(), AT, ROUTE, ROUTE_PLAYER));
    }

    @PactVerifyProvider("network.HubOpened v1")
    MessageAndMetadata hubOpened() {
        return WIRE.message(new HubOpened(id(), AT, HUB, ROUTE_PLAYER, CDG, 4, false, Money.cash(5_000_000)));
    }
}
