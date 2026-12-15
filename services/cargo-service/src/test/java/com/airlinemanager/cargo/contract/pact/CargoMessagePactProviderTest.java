package com.airlinemanager.cargo.contract.pact;

import au.com.dius.pact.provider.MessageAndMetadata;
import au.com.dius.pact.provider.PactVerifyProvider;
import au.com.dius.pact.provider.junit5.MessageTestTarget;
import au.com.dius.pact.provider.junit5.PactVerificationContext;
import au.com.dius.pact.provider.junit5.PactVerificationInvocationContextProvider;
import au.com.dius.pact.provider.junitsupport.Provider;
import au.com.dius.pact.provider.junitsupport.filter.InteractionFilter;
import au.com.dius.pact.provider.junitsupport.loader.PactFilter;
import au.com.dius.pact.provider.junitsupport.loader.PactFolder;
import com.airlinemanager.cargo.domain.event.CargoServicesChanged;
import com.airlinemanager.cargo.domain.model.CargoDay;
import com.airlinemanager.cargo.domain.model.CargoRouteLine;
import com.airlinemanager.cargo.domain.model.PlayerId;
import com.airlinemanager.contracttesting.PactDirs;
import com.airlinemanager.contracttesting.WireEnvelopes;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.TestTemplate;
import org.junit.jupiter.api.extension.ExtendWith;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Provider verification of cargo-service's messages (round 13 brief, C-f): the real domain events, mapped by the real
 * {@code OutboxDomainEventPublisher} and enveloped as the outbox relay does ({@link WireEnvelopes}). Consumers:
 * wallet-service ({@code CargoCommandsPactTest}) and operations-service ({@code CargoEventsPactTest}).
 */
@Tag("pact-provider")
@Provider("cargo-service")
@PactFolder(PactDirs.FROM_SERVICE)
@PactFilter(value = "Asynchronous/Messages", filter = InteractionFilter.ByInteractionType.class)
class CargoMessagePactProviderTest {

    static final WireEnvelopes WIRE = WireEnvelopes.of("cargo-service",
            "com.airlinemanager.cargo.adapter.out.messaging.OutboxDomainEventPublisher");
    static final Instant AT = Instant.parse("2026-12-14T10:00:00.123456Z");
    static final PlayerId PLAYER = PlayerId.of("55555555-6666-7777-8888-999999999999");
    static final LocalDate DAY = LocalDate.of(2026, 12, 13);

    @BeforeEach
    void target(PactVerificationContext context) {
        context.setTarget(new MessageTestTarget());
    }

    @TestTemplate
    @ExtendWith(PactVerificationInvocationContextProvider.class)
    void verify(PactVerificationContext context) {
        context.verifyInteraction();
    }

    /** The request of a real cargo day. */
    static MessageAndMetadata dayOf(CargoRouteLine line) {
        return WIRE.message(CargoDay.settle(PLAYER, DAY, List.of(line), AT).pullDomainEvents().get(0));
    }

    @PactVerifyProvider("wallet.CreditRequested v1: cargo.revenue in CASH")
    MessageAndMetadata revenue() {
        return dayOf(new CargoRouteLine(120, 73_080, 16_776, 0));
    }

    @PactVerifyProvider("wallet.DebitRequested v1: cargo.loss in CASH")
    MessageAndMetadata loss() {
        return dayOf(new CargoRouteLine(0, 0, 16_776, 0));
    }

    @PactVerifyProvider("cargo.CargoServicesChanged v1")
    MessageAndMetadata servicesChanged() {
        return WIRE.message(new CargoServicesChanged(UUID.randomUUID(), AT, PLAYER, 100, AT));
    }
}
