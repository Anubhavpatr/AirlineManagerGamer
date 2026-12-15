package com.airlinemanager.wallet.domain.cashflow;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;

class CashFlowCategoryTest {

    /** Every reason an asker sends today (fleet, network, operations in round 7; banking and research in round 8). */
    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource({
            "flight.revenue,    flights",
            "flight.loss,       flights",
            "aircraft.purchase, aircraft",
            "aircraft.sale,     aircraft",
            "aircraft.check_a,  maintenance",
            "aircraft.check_d,  maintenance",
            "route.open,        network",
            "hub.purchase,      network",
            "route.audit,       studies",
            "route.study,       studies",
            "aircraft.refund,   refunds",
            "route.refund,      refunds",
            "hub.refund,        refunds",
            "audit.refund,      refunds",
            "study.refund,      refunds",
            "loan.disbursement, loans",
            "loan.installment,  loans",
            "loan.repayment,    loans",
            "loan.refund,       loans",
            "research.budget,   research",
            "research.purchase, research",
            "research.refund,   research",
            "lab.convert,       research",
            "staff.hiring,      staff",
            "staff.payroll,     staff",
            "staff.training,    staff",
            "staff.refund,      refunds",
            "cargo.revenue,     cargo",
            "cargo.loss,        cargo",
    })
    void everyKnownReasonHasItsCategory(String reason, String category) {
        assertThat(CashFlowCategory.of(reason).code()).isEqualTo(category);
    }

    @Test
    void theTableCoversEveryKnownReasonAndNothingMapsToOtherByName() {
        assertThat(CashFlowCategory.KNOWN).hasSize(29).doesNotContainValue(CashFlowCategory.OTHER);
    }

    @ParameterizedTest
    @ValueSource(strings = {"route.close", "reward.daily_login", "loan.payment", "research", "lab.conversion", "flight", "refund", ".refund",
            "aircraft.lease", "", "ROUTE.OPEN", "route.open.extra"})
    @NullSource
    void anUnknownReasonIsOtherNeverAnError(String reason) {
        assertThat(CashFlowCategory.of(reason)).isEqualTo(CashFlowCategory.OTHER);
    }

    @Test
    void aFutureRefundReasonIsStillARefund() {
        assertThat(CashFlowCategory.of("lease.refund")).isEqualTo(CashFlowCategory.REFUNDS);
        assertThat(CashFlowCategory.of("operations.fare_change.refund")).isEqualTo(CashFlowCategory.REFUNDS);
    }

    /** Published codes and order (the summary's byCategory order); never change them. */
    @Test
    void codesAndOrderAreStable() {
        assertThat(Arrays.stream(CashFlowCategory.values()).map(CashFlowCategory::code))
                .containsExactly("flights", "aircraft", "maintenance", "network", "studies", "refunds", "loans",
                        "research", "staff", "cargo", "other");
    }

    /** Round 10 (brief B3): hiring and payroll are staff; the staff refund is a refund like the older ones. */
    @Test
    void staffReasonsAndTheirRefund() {
        assertThat(CashFlowCategory.of("staff.hiring")).isEqualTo(CashFlowCategory.STAFF);
        assertThat(CashFlowCategory.of("staff.payroll")).isEqualTo(CashFlowCategory.STAFF);
        assertThat(CashFlowCategory.of("staff.refund")).isEqualTo(CashFlowCategory.REFUNDS);
    }

    /** Round 12 (ADR 0041): a training is staff; its refund is the existing staff.refund, still a refund. */
    @Test
    void trainingIsStaff() {
        assertThat(CashFlowCategory.of("staff.training")).isEqualTo(CashFlowCategory.STAFF);
        assertThat(CashFlowCategory.of("staff.refund")).isEqualTo(CashFlowCategory.REFUNDS);
    }

    /** Round 13 (ADR 0045): the daily cargo results are cargo, not flights; any other cargo reason is unknown. */
    @Test
    void cargoResultsAreCargo() {
        assertThat(CashFlowCategory.of("cargo.revenue")).isEqualTo(CashFlowCategory.CARGO);
        assertThat(CashFlowCategory.of("cargo.loss")).isEqualTo(CashFlowCategory.CARGO);
        assertThat(CashFlowCategory.of("cargo.fee")).isEqualTo(CashFlowCategory.OTHER);
    }

    /** Round 8: a loan or research refund stays with its context; other refunds are still refunds. */
    @Test
    void loanAndResearchRefundsBelongToTheirContext() {
        assertThat(CashFlowCategory.of("loan.refund")).isEqualTo(CashFlowCategory.LOANS);
        assertThat(CashFlowCategory.of("research.refund")).isEqualTo(CashFlowCategory.RESEARCH);
        assertThat(CashFlowCategory.of("hub.refund")).isEqualTo(CashFlowCategory.REFUNDS);
        assertThat(CashFlowCategory.of("lab.refund")).isEqualTo(CashFlowCategory.REFUNDS);
    }
}
