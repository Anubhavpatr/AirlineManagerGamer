package com.airlinemanager.wallet.domain;

import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.wallet.domain.event.WalletCredited;
import com.airlinemanager.wallet.domain.event.WalletDebited;
import com.airlinemanager.wallet.domain.event.WalletOpened;
import com.airlinemanager.wallet.domain.exception.InsufficientFundsException;
import com.airlinemanager.wallet.domain.model.Currency;
import com.airlinemanager.wallet.domain.model.Money;
import com.airlinemanager.wallet.domain.model.PlayerId;
import com.airlinemanager.wallet.domain.model.StartingBalances;
import com.airlinemanager.wallet.domain.model.Wallet;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.EnumMap;
import java.util.Map;
import java.util.UUID;

import static com.airlinemanager.wallet.domain.model.Currency.CASH;
import static com.airlinemanager.wallet.domain.model.Currency.CREDITS;
import static com.airlinemanager.wallet.domain.model.Currency.PRESTIGE;
import static com.airlinemanager.wallet.domain.model.Currency.RESEARCH_POINTS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class WalletTest {

    static final Instant T0 = Instant.parse("2026-12-11T04:14:51Z");
    static final Instant T1 = T0.plusSeconds(60);
    static final StartingBalances START = StartingBalances.of(Map.of(
            CASH, 5_000_000L, CREDITS, 100L, PRESTIGE, 0L, RESEARCH_POINTS, 0L));

    final PlayerId id = new PlayerId(UUID.randomUUID());

    Wallet openedWallet() {
        Wallet wallet = Wallet.open(id, START, T0);
        wallet.pullDomainEvents();
        return wallet;
    }

    static Money money(Currency c, long amount) {
        return new Money(c, amount);
    }

    @Test
    void openHoldsStartingBalancesForEveryCurrencyAndRecordsWalletOpened() {
        Wallet wallet = Wallet.open(id, START, T0);

        assertThat(wallet.balance(CASH)).isEqualTo(money(CASH, 5_000_000));
        assertThat(wallet.balance(CREDITS)).isEqualTo(money(CREDITS, 100));
        assertThat(wallet.balances()).containsOnlyKeys(Currency.values());
        assertThat(wallet.pullDomainEvents()).singleElement()
                .isInstanceOfSatisfying(WalletOpened.class, e -> {
                    assertThat(e.playerId()).isEqualTo(id);
                    assertThat(e.balances()).isEqualTo(START.balances());
                    assertThat(e.occurredAt()).isEqualTo(T0);
                });
    }

    @Test
    void creditAddsAndRecordsWalletCredited() {
        Wallet wallet = openedWallet();

        wallet.credit(money(PRESTIGE, 2_800), T1);

        assertThat(wallet.balance(PRESTIGE)).isEqualTo(money(PRESTIGE, 2_800));
        assertThat(wallet.updatedAt()).isEqualTo(T1);
        assertThat(wallet.pullDomainEvents()).singleElement()
                .isInstanceOfSatisfying(WalletCredited.class, e -> {
                    assertThat(e.amount()).isEqualTo(money(PRESTIGE, 2_800));
                    assertThat(e.newBalance()).isEqualTo(money(PRESTIGE, 2_800));
                });
    }

    @Test
    void debitTakesAndRecordsWalletDebited() {
        Wallet wallet = openedWallet();

        wallet.debit(money(CASH, 1_000_000), T1);

        assertThat(wallet.balance(CASH)).isEqualTo(money(CASH, 4_000_000));
        assertThat(wallet.pullDomainEvents()).singleElement()
                .isInstanceOfSatisfying(WalletDebited.class, e -> {
                    assertThat(e.amount()).isEqualTo(money(CASH, 1_000_000));
                    assertThat(e.newBalance()).isEqualTo(money(CASH, 4_000_000));
                });
    }

    @Test
    void debitOfTheWholeBalanceLeavesZero() {
        Wallet wallet = openedWallet();

        wallet.debit(money(CREDITS, 100), T1);

        assertThat(wallet.balance(CREDITS)).isEqualTo(Money.zero(CREDITS));
    }

    @Test
    void overdraftIsRejectedAndChangesNothing() {
        Wallet wallet = openedWallet();

        assertThatThrownBy(() -> wallet.debit(money(CREDITS, 101), T1))
                .isInstanceOfSatisfying(InsufficientFundsException.class,
                        e -> assertThat(e.code()).isEqualTo("wallet.insufficient_funds"));
        assertThat(wallet.balance(CREDITS)).isEqualTo(money(CREDITS, 100));
        assertThat(wallet.updatedAt()).isEqualTo(T0);
        assertThat(wallet.pullDomainEvents()).isEmpty();
    }

    @Test
    void zeroAmountsAreRejected() {
        Wallet wallet = openedWallet();

        assertThatThrownBy(() -> wallet.credit(Money.zero(CASH), T1))
                .isInstanceOfSatisfying(InvariantViolationException.class,
                        e -> assertThat(e.code()).isEqualTo("wallet.invalid_amount"));
        assertThatThrownBy(() -> wallet.debit(Money.zero(CASH), T1)).isInstanceOf(InvariantViolationException.class);
    }

    @Test
    void creditBeyondLongMaxIsRejected() {
        Wallet wallet = openedWallet();

        assertThatThrownBy(() -> wallet.credit(money(CASH, Long.MAX_VALUE), T1))
                .isInstanceOfSatisfying(InvariantViolationException.class,
                        e -> assertThat(e.code()).isEqualTo("wallet.balance_overflow"));
        assertThat(wallet.balance(CASH)).isEqualTo(money(CASH, 5_000_000));
    }

    @Test
    void restoreRequiresEveryCurrencyAndRecordsNoEvents() {
        Map<Currency, Money> partial = new EnumMap<>(Currency.class);
        partial.put(CASH, money(CASH, 1));

        assertThatThrownBy(() -> Wallet.restore(id, partial, T0, T0)).isInstanceOf(InvariantViolationException.class);
        assertThat(Wallet.restore(id, START.balances(), T0, T0).pullDomainEvents()).isEmpty();
    }
}
