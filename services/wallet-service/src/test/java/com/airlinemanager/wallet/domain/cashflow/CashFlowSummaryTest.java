package com.airlinemanager.wallet.domain.cashflow;

import com.airlinemanager.wallet.domain.cashflow.CashFlowSummary.CategoryTotal;
import com.airlinemanager.wallet.domain.model.Currency;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

import static com.airlinemanager.wallet.domain.cashflow.MovementOutcome.CREDITED;
import static com.airlinemanager.wallet.domain.cashflow.MovementOutcome.DEBITED;
import static com.airlinemanager.wallet.domain.cashflow.MovementOutcome.DEBIT_REJECTED;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CashFlowSummaryTest {

    static final CashFlowPeriod WEEK = new CashFlowPeriod(Instant.parse("2026-12-06T00:00:00Z"),
            Instant.parse("2026-12-13T00:00:00Z"));

    @Test
    void incomeExpensesAndNetPerCategoryAndInTotal() {
        CashFlowSummary summary = CashFlowSummary.of(WEEK, Currency.CASH, List.of(
                new ReasonTotal("flight.revenue", CREDITED, 300_000, 3),
                new ReasonTotal("flight.loss", DEBITED, 50_000, 1),
                new ReasonTotal("aircraft.purchase", DEBITED, 2_000_000, 1),
                new ReasonTotal("aircraft.sale", CREDITED, 800_000, 1),
                new ReasonTotal("route.refund", CREDITED, 70_000, 1),
                new ReasonTotal("hub.refund", CREDITED, 30_000, 2),
                new ReasonTotal("mystery.bonus", CREDITED, 5, 1)));

        assertThat(summary.income()).isEqualTo(300_000 + 800_000 + 70_000 + 30_000 + 5);
        assertThat(summary.expenses()).isEqualTo(50_000 + 2_000_000);
        assertThat(summary.net()).isEqualTo(summary.income() - summary.expenses()).isEqualTo(-849_995);
        assertThat(summary.byCategory()).containsExactly(
                new CategoryTotal(CashFlowCategory.FLIGHTS, 300_000, 50_000, 4),
                new CategoryTotal(CashFlowCategory.AIRCRAFT, 800_000, 2_000_000, 2),
                new CategoryTotal(CashFlowCategory.MAINTENANCE, 0, 0, 0),
                new CategoryTotal(CashFlowCategory.NETWORK, 0, 0, 0),
                new CategoryTotal(CashFlowCategory.STUDIES, 0, 0, 0),
                new CategoryTotal(CashFlowCategory.REFUNDS, 100_000, 0, 3),
                new CategoryTotal(CashFlowCategory.LOANS, 0, 0, 0),
                new CategoryTotal(CashFlowCategory.RESEARCH, 0, 0, 0),
                new CategoryTotal(CashFlowCategory.STAFF, 0, 0, 0),
                new CategoryTotal(CashFlowCategory.CARGO, 0, 0, 0),
                new CategoryTotal(CashFlowCategory.OTHER, 5, 0, 1));
        assertThat(summary.byCategory().get(1).net()).isEqualTo(-1_200_000);
    }

    @Test
    void categoriesAddUpToTheTotals() {
        CashFlowSummary summary = CashFlowSummary.of(WEEK, Currency.CASH, List.of(
                new ReasonTotal("route.open", DEBITED, 120_000, 2),
                new ReasonTotal("route.audit", DEBITED, 30_000, 1),
                new ReasonTotal("flight.revenue", CREDITED, 99_000, 5)));

        assertThat(summary.byCategory().stream().mapToLong(CategoryTotal::income).sum()).isEqualTo(summary.income());
        assertThat(summary.byCategory().stream().mapToLong(CategoryTotal::expenses).sum()).isEqualTo(summary.expenses());
        assertThat(summary.byCategory().stream().mapToLong(CategoryTotal::net).sum()).isEqualTo(summary.net());
    }

    @Test
    void rejectedDebitsAreNotCounted() {
        CashFlowSummary summary = CashFlowSummary.of(WEEK, Currency.CASH, List.of(
                new ReasonTotal("hub.purchase", DEBIT_REJECTED, 9_000_000, 4)));

        assertThat(summary.income()).isZero();
        assertThat(summary.expenses()).isZero();
        assertThat(summary.byCategory()).allSatisfy(c -> assertThat(c.count()).isZero());
    }

    @Test
    void noMovementsIsAllZerosWithEveryCategory() {
        CashFlowSummary summary = CashFlowSummary.of(WEEK, Currency.CREDITS, List.of());

        assertThat(summary.net()).isZero();
        assertThat(summary.currency()).isEqualTo(Currency.CREDITS);
        assertThat(summary.byCategory()).extracting(CategoryTotal::category)
                .containsExactly(CashFlowCategory.values());
    }

    @Test
    void overflowThrowsInsteadOfWrapping() {
        assertThatThrownBy(() -> CashFlowSummary.of(WEEK, Currency.CASH, List.of(
                new ReasonTotal("flight.revenue", CREDITED, Long.MAX_VALUE, 1),
                new ReasonTotal("aircraft.sale", CREDITED, 1, 1)))).isInstanceOf(ArithmeticException.class);
    }
}
