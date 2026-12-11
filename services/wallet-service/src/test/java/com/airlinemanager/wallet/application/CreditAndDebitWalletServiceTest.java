package com.airlinemanager.wallet.application;

import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.wallet.application.InMemoryFakes.InMemoryProcessedEvents;
import com.airlinemanager.wallet.application.InMemoryFakes.InMemoryWalletRepository;
import com.airlinemanager.wallet.application.InMemoryFakes.InMemoryWalletRequestLog;
import com.airlinemanager.wallet.application.InMemoryFakes.RecordingDomainEventPublisher;
import com.airlinemanager.wallet.application.port.in.CreditWalletCommand;
import com.airlinemanager.wallet.application.port.in.CreditWalletUseCase;
import com.airlinemanager.wallet.application.port.in.DebitWalletCommand;
import com.airlinemanager.wallet.application.port.in.DebitWalletUseCase;
import com.airlinemanager.wallet.application.service.CreditWalletService;
import com.airlinemanager.wallet.application.service.DebitWalletService;
import com.airlinemanager.wallet.domain.event.WalletCredited;
import com.airlinemanager.wallet.domain.event.WalletDebitRejected;
import com.airlinemanager.wallet.domain.event.WalletDebited;
import com.airlinemanager.wallet.domain.event.WalletRequestEvent;
import com.airlinemanager.wallet.domain.exception.WalletNotFoundException;
import com.airlinemanager.wallet.domain.model.Money;
import com.airlinemanager.wallet.domain.model.PlayerId;
import com.airlinemanager.wallet.domain.model.Reason;
import com.airlinemanager.wallet.domain.model.RequestId;
import com.airlinemanager.wallet.domain.model.StartingBalances;
import com.airlinemanager.wallet.domain.model.Wallet;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.UUID;

import static com.airlinemanager.wallet.domain.model.Currency.CASH;
import static com.airlinemanager.wallet.domain.model.Currency.CREDITS;
import static com.airlinemanager.wallet.domain.model.Currency.PRESTIGE;
import static com.airlinemanager.wallet.domain.model.Currency.RESEARCH_POINTS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CreditAndDebitWalletServiceTest {

    static final Instant T0 = Instant.parse("2026-12-11T04:14:51Z");
    static final Instant NOW = T0.plusSeconds(60);
    static final StartingBalances START = StartingBalances.of(Map.of(
            CASH, 5_000_000L, CREDITS, 100L, PRESTIGE, 0L, RESEARCH_POINTS, 0L));
    static final Reason ROUTE_OPEN = new Reason("route.open");

    final InMemoryWalletRepository wallets = new InMemoryWalletRepository();
    final InMemoryWalletRequestLog requestLog = new InMemoryWalletRequestLog();
    final InMemoryProcessedEvents inbox = new InMemoryProcessedEvents();
    final RecordingDomainEventPublisher publisher = new RecordingDomainEventPublisher();
    final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    final CreditWalletService credit = new CreditWalletService(wallets, requestLog, inbox, publisher, clock);
    final DebitWalletService debit = new DebitWalletService(wallets, requestLog, inbox, publisher, clock);
    final PlayerId id = new PlayerId(UUID.randomUUID());

    @BeforeEach
    void openWallet() {
        Wallet wallet = Wallet.open(id, START, T0);
        wallet.pullDomainEvents();
        wallets.save(wallet);
    }

    static Money cash(long amount) {
        return new Money(CASH, amount);
    }

    DebitWalletCommand debitCommand(RequestId requestId, Money amount) {
        return new DebitWalletCommand(UUID.randomUUID(), requestId, id, amount, ROUTE_OPEN);
    }

    CreditWalletCommand creditCommand(RequestId requestId, Money amount) {
        return new CreditWalletCommand(UUID.randomUUID(), requestId, id, amount, new Reason("route.close"));
    }

    static RequestId newRequest() {
        return new RequestId(UUID.randomUUID());
    }

    @Test
    void creditAddsUnderALockAndPublishesWalletCredited() {
        RequestId request = newRequest();

        assertThat(credit.credit(creditCommand(request, cash(250_000)))).isEqualTo(CreditWalletUseCase.Outcome.CREDITED);

        assertThat(wallets.wallets.get(id).balance(CASH)).isEqualTo(cash(5_250_000));
        assertThat(wallets.locks).containsExactly("update:" + id);
        assertThat(publisher.published).singleElement().isInstanceOfSatisfying(WalletCredited.class, e -> {
            assertThat(e.requestId()).isEqualTo(request);
            assertThat(e.occurredAt()).isEqualTo(NOW);
            assertThat(e.balances().get(CASH)).isEqualTo(cash(5_250_000));
        });
        assertThat(requestLog.answers).containsOnlyKeys(request);
    }

    @Test
    void debitTakesUnderALockAndPublishesWalletDebited() {
        RequestId request = newRequest();

        assertThat(debit.debit(debitCommand(request, cash(1_000_000)))).isEqualTo(DebitWalletUseCase.Outcome.DEBITED);

        assertThat(wallets.wallets.get(id).balance(CASH)).isEqualTo(cash(4_000_000));
        assertThat(wallets.locks).containsExactly("update:" + id);
        assertThat(publisher.published).singleElement().isInstanceOfSatisfying(WalletDebited.class, e -> {
            assertThat(e.requestId()).isEqualTo(request);
            assertThat(e.reason()).isEqualTo(ROUTE_OPEN);
            assertThat(e.balances().get(CASH)).isEqualTo(cash(4_000_000));
        });
        assertThat(requestLog.answers.get(request)).isSameAs(publisher.published.get(0));
    }

    @Test
    void insufficientFundsPublishesWalletDebitRejectedAndChangesNothing() {
        RequestId request = newRequest();

        assertThat(debit.debit(debitCommand(request, cash(5_000_001)))).isEqualTo(DebitWalletUseCase.Outcome.REJECTED);

        assertThat(wallets.wallets.get(id).balance(CASH)).isEqualTo(cash(5_000_000));
        assertThat(publisher.published).singleElement().isInstanceOfSatisfying(WalletDebitRejected.class, e -> {
            assertThat(e.requestId()).isEqualTo(request);
            assertThat(e.rejectionCode()).isEqualTo("wallet.insufficient_funds");
            assertThat(e.balances().get(CASH)).isEqualTo(cash(5_000_000));
        });
        assertThat(requestLog.answers).containsKey(request);
    }

    @Test
    void repeatedRequestIdNeverDebitsTwiceAndRepublishesTheSameAnswer() {
        RequestId request = newRequest();
        debit.debit(debitCommand(request, cash(1_000_000)));

        // The asker retries: a new message, the same request id.
        assertThat(debit.debit(debitCommand(request, cash(1_000_000))))
                .isEqualTo(DebitWalletUseCase.Outcome.REPEATED_REQUEST);

        assertThat(wallets.wallets.get(id).balance(CASH)).isEqualTo(cash(4_000_000));
        assertThat(publisher.published).hasSize(2).allSatisfy(e -> assertThat(e).isInstanceOf(WalletDebited.class));
        WalletRequestEvent first = (WalletRequestEvent) publisher.published.get(0);
        WalletRequestEvent again = (WalletRequestEvent) publisher.published.get(1);
        assertThat(again.eventId()).isNotEqualTo(first.eventId());
        assertThat(again).usingRecursiveComparison().ignoringFields("eventId").isEqualTo(first);
    }

    @Test
    void repeatedRejectedRequestStaysRejectedEvenAfterTheBalanceGrew() {
        RequestId request = newRequest();
        debit.debit(debitCommand(request, cash(6_000_000)));
        credit.credit(creditCommand(newRequest(), cash(2_000_000)));

        assertThat(debit.debit(debitCommand(request, cash(6_000_000))))
                .isEqualTo(DebitWalletUseCase.Outcome.REPEATED_REQUEST);

        assertThat(wallets.wallets.get(id).balance(CASH)).isEqualTo(cash(7_000_000));
        assertThat(publisher.published.get(2)).isInstanceOfSatisfying(WalletDebitRejected.class,
                e -> assertThat(e.balances().get(CASH)).isEqualTo(cash(5_000_000)));
    }

    @Test
    void repeatedCreditRequestCreditsOnce() {
        RequestId request = newRequest();
        credit.credit(creditCommand(request, cash(1)));

        assertThat(credit.credit(creditCommand(request, cash(1)))).isEqualTo(CreditWalletUseCase.Outcome.REPEATED_REQUEST);

        assertThat(wallets.wallets.get(id).balance(CASH)).isEqualTo(cash(5_000_001));
        assertThat(publisher.published).hasSize(2).allSatisfy(e -> assertThat(e).isInstanceOf(WalletCredited.class));
    }

    @Test
    void duplicateDeliveryOfTheSameMessageIsDroppedSilently() {
        DebitWalletCommand command = debitCommand(newRequest(), cash(1_000_000));
        debit.debit(command);

        assertThat(debit.debit(command)).isEqualTo(DebitWalletUseCase.Outcome.DUPLICATE_EVENT);

        assertThat(wallets.wallets.get(id).balance(CASH)).isEqualTo(cash(4_000_000));
        assertThat(publisher.published).hasSize(1);
        assertThat(wallets.locks).hasSize(1);
    }

    @Test
    void requestIdReusedForAnotherRequestIsRefused() {
        RequestId request = newRequest();
        debit.debit(debitCommand(request, cash(1_000_000)));

        assertThatThrownBy(() -> debit.debit(debitCommand(request, cash(2_000_000))))
                .isInstanceOfSatisfying(InvariantViolationException.class,
                        e -> assertThat(e.code()).isEqualTo("wallet.request_id_reused"));
        assertThatThrownBy(() -> credit.credit(creditCommand(request, cash(1_000_000))))
                .isInstanceOf(InvariantViolationException.class);
        assertThat(wallets.wallets.get(id).balance(CASH)).isEqualTo(cash(4_000_000));
        assertThat(publisher.published).hasSize(1);
    }

    @Test
    void walletNotOpenedYetIsNotFound() {
        PlayerId stranger = new PlayerId(UUID.randomUUID());

        assertThatThrownBy(() -> debit.debit(new DebitWalletCommand(UUID.randomUUID(), newRequest(), stranger,
                cash(1), ROUTE_OPEN))).isInstanceOf(WalletNotFoundException.class);
        assertThatThrownBy(() -> credit.credit(new CreditWalletCommand(UUID.randomUUID(), newRequest(), stranger,
                cash(1), ROUTE_OPEN))).isInstanceOf(WalletNotFoundException.class);
        assertThat(publisher.published).isEmpty();
    }
}
