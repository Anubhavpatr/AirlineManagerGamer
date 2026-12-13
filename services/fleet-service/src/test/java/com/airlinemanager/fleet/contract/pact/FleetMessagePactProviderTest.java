package com.airlinemanager.fleet.contract.pact;

import au.com.dius.pact.provider.MessageAndMetadata;
import au.com.dius.pact.provider.PactVerifyProvider;
import au.com.dius.pact.provider.junit5.MessageTestTarget;
import au.com.dius.pact.provider.junit5.PactVerificationContext;
import au.com.dius.pact.provider.junit5.PactVerificationInvocationContextProvider;
import au.com.dius.pact.provider.junitsupport.Provider;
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
import java.util.UUID;

/**
 * Provider verification of fleet-service's messages (round 9 brief P-c): for each interaction a consumer pact
 * names, the real domain event, mapped by the real {@code OutboxDomainEventPublisher} and enveloped as the outbox
 * relay does ({@link WireEnvelopes}).
 */
@Tag("pact-provider")
@Provider("fleet-service")
@PactFolder(PactDirs.FROM_SERVICE)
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
}
