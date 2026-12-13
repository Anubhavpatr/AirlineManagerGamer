package com.airlinemanager.network.contract.pact;

import au.com.dius.pact.provider.MessageAndMetadata;
import au.com.dius.pact.provider.PactVerifyProvider;
import au.com.dius.pact.provider.junit5.MessageTestTarget;
import au.com.dius.pact.provider.junit5.PactVerificationContext;
import au.com.dius.pact.provider.junit5.PactVerificationInvocationContextProvider;
import au.com.dius.pact.provider.junitsupport.Provider;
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
}
