package com.airlinemanager.wallet.domain.cashflow;

import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.wallet.domain.model.Currency;
import com.airlinemanager.wallet.domain.model.RequestId;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class WalletMovementTest {

    static final Instant AT = Instant.parse("2026-12-13T08:00:00Z");

    static WalletMovement movement(MovementOutcome outcome, long amount, String reason, long balanceAfter) {
        return new WalletMovement(new RequestId(UUID.randomUUID()), AT, outcome, Currency.CASH, amount, reason,
                balanceAfter, outcome == MovementOutcome.DEBIT_REJECTED ? "wallet.insufficient_funds" : null);
    }

    @Test
    void creditsArePositiveDebitsNegativeRejectedZero() {
        assertThat(MovementOutcome.CREDITED.signedAmount(1_500)).isEqualTo(1_500);
        assertThat(MovementOutcome.DEBITED.signedAmount(1_500)).isEqualTo(-1_500);
        assertThat(MovementOutcome.DEBIT_REJECTED.signedAmount(1_500)).isZero();
    }

    @Test
    void onlyMovementsThatChangedTheBalanceCount() {
        assertThat(MovementOutcome.CREDITED.movedMoney()).isTrue();
        assertThat(MovementOutcome.DEBITED.movedMoney()).isTrue();
        assertThat(MovementOutcome.DEBIT_REJECTED.movedMoney()).isFalse();
    }

    @Test
    void aMovementKnowsItsSignedAmountCategoryAndCursor() {
        WalletMovement sale = movement(MovementOutcome.CREDITED, 900_000, "aircraft.sale", 5_900_000);
        WalletMovement route = movement(MovementOutcome.DEBITED, 120_000, "route.open", 5_780_000);
        WalletMovement rejected = movement(MovementOutcome.DEBIT_REJECTED, 9_000_000, "hub.purchase", 5_780_000);

        assertThat(sale.amount()).isEqualTo(900_000);
        assertThat(sale.category()).isEqualTo(CashFlowCategory.AIRCRAFT);
        assertThat(route.amount()).isEqualTo(-120_000);
        assertThat(rejected.amount()).isZero();
        assertThat(rejected.requestedAmount()).isEqualTo(9_000_000);
        assertThat(rejected.balanceAfter()).isEqualTo(route.balanceAfter());
        assertThat(sale.cursor()).isEqualTo(new HistoryCursor(AT, sale.requestId().value()));
    }

    @Test
    void theRejectionCodeIsSetExactlyForARejectedDebit() {
        RequestId id = new RequestId(UUID.randomUUID());
        assertThatThrownBy(() -> new WalletMovement(id, AT, MovementOutcome.DEBITED, Currency.CASH, 1, "route.open", 0,
                "wallet.insufficient_funds")).isInstanceOf(InvariantViolationException.class);
        assertThatThrownBy(() -> new WalletMovement(id, AT, MovementOutcome.DEBIT_REJECTED, Currency.CASH, 1,
                "route.open", 0, null)).isInstanceOf(InvariantViolationException.class);
        assertThatThrownBy(() -> new WalletMovement(id, AT, MovementOutcome.CREDITED, Currency.CASH, 0, "route.open", 0,
                null)).isInstanceOf(InvariantViolationException.class);
    }
}
