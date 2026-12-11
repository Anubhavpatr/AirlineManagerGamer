package com.airlinemanager.wallet.domain;

import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.wallet.domain.model.Money;
import com.airlinemanager.wallet.domain.model.PlayerId;
import com.airlinemanager.wallet.domain.model.StartingBalances;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static com.airlinemanager.wallet.domain.model.Currency.CASH;
import static com.airlinemanager.wallet.domain.model.Currency.CREDITS;
import static com.airlinemanager.wallet.domain.model.Currency.PRESTIGE;
import static com.airlinemanager.wallet.domain.model.Currency.RESEARCH_POINTS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MoneyAndStartingBalancesTest {

    @Test
    void moneyIsNeverNegative() {
        assertThatThrownBy(() -> new Money(CASH, -1)).isInstanceOfSatisfying(InvariantViolationException.class,
                e -> assertThat(e.code()).isEqualTo("wallet.invalid_amount"));
        assertThatThrownBy(() -> new Money(CASH, 5).minus(new Money(CASH, 6)))
                .isInstanceOf(InvariantViolationException.class);
    }

    @Test
    void arithmeticStaysWithinOneCurrency() {
        assertThat(new Money(CASH, 5).plus(new Money(CASH, 7))).isEqualTo(new Money(CASH, 12));
        assertThat(new Money(CASH, 7).minus(new Money(CASH, 7)).isZero()).isTrue();
        assertThatThrownBy(() -> new Money(CASH, 5).plus(new Money(CREDITS, 1)))
                .isInstanceOfSatisfying(InvariantViolationException.class,
                        e -> assertThat(e.code()).isEqualTo("wallet.currency_mismatch"));
    }

    @Test
    void startingBalancesMustNameEveryCurrency() {
        assertThatThrownBy(() -> StartingBalances.of(Map.of(CASH, 1L, CREDITS, 1L, PRESTIGE, 1L)))
                .isInstanceOfSatisfying(InvariantViolationException.class,
                        e -> assertThat(e.code()).isEqualTo("wallet.invalid_starting_balances"));
        assertThatThrownBy(() -> StartingBalances.of(Map.of(CASH, -1L, CREDITS, 1L, PRESTIGE, 1L, RESEARCH_POINTS, 1L)))
                .isInstanceOf(InvariantViolationException.class);
        assertThat(StartingBalances.of(Map.of(CASH, 0L, CREDITS, 0L, PRESTIGE, 0L, RESEARCH_POINTS, 0L))
                .balances()).hasSize(4);
    }

    @Test
    void playerIdMustBeAUuid() {
        assertThatThrownBy(() -> PlayerId.of("42")).isInstanceOfSatisfying(InvariantViolationException.class,
                e -> assertThat(e.code()).isEqualTo("wallet.invalid_player_id"));
    }
}
