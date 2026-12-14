package com.airlinemanager.wallet.contract.pact;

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
import com.airlinemanager.wallet.domain.event.WalletCredited;
import com.airlinemanager.wallet.domain.event.WalletDebitRejected;
import com.airlinemanager.wallet.domain.event.WalletDebited;
import com.airlinemanager.wallet.domain.event.WalletOpened;
import com.airlinemanager.wallet.domain.model.Currency;
import com.airlinemanager.wallet.domain.model.Money;
import com.airlinemanager.wallet.domain.model.PlayerId;
import com.airlinemanager.wallet.domain.model.Reason;
import com.airlinemanager.wallet.domain.model.RequestId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.TestTemplate;
import org.junit.jupiter.api.extension.ExtendWith;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * Provider verification of wallet-service's events (round 9 brief P-c) for network, fleet, operations, banking,
 * research and home-view: real domain events, real outbox mapping, the relay's envelope.
 */
@Tag("pact-provider")
@Provider("wallet-service")
@PactFolder(PactDirs.FROM_SERVICE)
@PactFilter(value = "Asynchronous/Messages", filter = InteractionFilter.ByInteractionType.class)
class WalletMessagePactProviderTest {

    static final WireEnvelopes WIRE = WireEnvelopes.of("wallet-service",
            "com.airlinemanager.wallet.adapter.out.messaging.OutboxDomainEventPublisher");
    static final PlayerId PLAYER = PlayerId.of("33333333-4444-5555-6666-777777777777");
    static final RequestId REQUEST = RequestId.of("44444444-5555-6666-7777-888888888888");
    static final Instant AT = Instant.parse("2026-12-14T10:00:00.123456Z");
    static final Money AMOUNT = new Money(Currency.CASH, 250_000);

    static Map<Currency, Money> balances(long cash) {
        return Map.of(Currency.CASH, new Money(Currency.CASH, cash), Currency.CREDITS, new Money(Currency.CREDITS, 20),
                Currency.PRESTIGE, new Money(Currency.PRESTIGE, 3),
                Currency.RESEARCH_POINTS, new Money(Currency.RESEARCH_POINTS, 400));
    }

    @BeforeEach
    void target(PactVerificationContext context) {
        context.setTarget(new MessageTestTarget());
    }

    @TestTemplate
    @ExtendWith(PactVerificationInvocationContextProvider.class)
    void verify(PactVerificationContext context) {
        context.verifyInteraction();
    }

    @PactVerifyProvider("wallet.WalletOpened v1")
    MessageAndMetadata walletOpened() {
        return WIRE.message(new WalletOpened(UUID.randomUUID(), AT, PLAYER, balances(1_500_000)));
    }

    @PactVerifyProvider("wallet.WalletCredited v1")
    MessageAndMetadata walletCredited() {
        return WIRE.message(new WalletCredited(UUID.randomUUID(), AT, PLAYER, REQUEST, AMOUNT,
                new Reason("loan.disbursement"), balances(1_750_000)));
    }

    @PactVerifyProvider("wallet.WalletDebited v1")
    MessageAndMetadata walletDebited() {
        return WIRE.message(new WalletDebited(UUID.randomUUID(), AT, PLAYER, REQUEST, AMOUNT,
                new Reason("route.open"), balances(1_250_000)));
    }

    @PactVerifyProvider("wallet.WalletDebitRejected v1")
    MessageAndMetadata walletDebitRejected() {
        return WIRE.message(new WalletDebitRejected(UUID.randomUUID(), AT, PLAYER, REQUEST, AMOUNT,
                new Reason("route.open"), balances(100_000), WalletDebitRejected.INSUFFICIENT_FUNDS));
    }
}
