package com.airlinemanager.research.domain;

import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.research.domain.event.LabCreditRequested;
import com.airlinemanager.research.domain.event.LabDebitRequested;
import com.airlinemanager.research.domain.event.LabRefundRequested;
import com.airlinemanager.research.domain.exception.LabAmountOutOfRangeException;
import com.airlinemanager.research.domain.model.ConversionId;
import com.airlinemanager.research.domain.model.LabConversion;
import com.airlinemanager.research.domain.model.LabLimits;
import com.airlinemanager.research.domain.model.LabRate;
import com.airlinemanager.research.domain.model.LabStatus;
import com.airlinemanager.research.domain.model.PaymentOutcome;
import com.airlinemanager.research.domain.model.RequestId;
import com.airlinemanager.research.domain.model.ResearchRequestIds;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import static com.airlinemanager.research.domain.Fixtures.NOW;
import static com.airlinemanager.research.domain.Fixtures.PLAYER;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LabTest {

    static final LabLimits LIMITS = new LabLimits(100_000, 1_000_000);
    static final LocalDate DAY = LocalDate.parse("2066-01-01");
    static final Duration TIMEOUT = Duration.ofMinutes(2);
    static final ConversionId ID = new ConversionId(UUID.fromString("aaaaaaaa-0000-0000-0000-000000000001"));

    @Test
    void theRateIsAFixedFunctionOfTheGameDay() {
        // values from an independent FNV-1a implementation (Python), see the decision log, item 9
        assertThat(LabRate.perMille(LocalDate.parse("2066-01-01"))).isEqualTo(922);
        assertThat(LabRate.perMille(LocalDate.parse("2026-12-14"))).isEqualTo(954);
        assertThat(LabRate.perMille(LocalDate.parse("2026-12-15"))).isEqualTo(676);
    }

    @Test
    void theRateStaysWithin500And1000AndVaries() {
        Set<Integer> seen = new HashSet<>();
        for (int d = 0; d < 3 * 365; d++) {
            int rate = LabRate.perMille(DAY.plusDays(d));
            assertThat(rate).isBetween(500, 1000);
            seen.add(rate);
        }
        assertThat(seen.size()).isGreaterThan(300);
    }

    @Test
    void cashIsTheFloorOfRpTimesTheRate() {
        assertThat(LabRate.cashFor(100_001, 999)).isEqualTo(99_900); // 99,900.999
        assertThat(LabRate.cashFor(1_000_000, 500)).isEqualTo(500_000);
        assertThatThrownBy(() -> LabRate.cashFor(1, 499)).isInstanceOf(InvariantViolationException.class);
    }

    @Test
    void theAmountRangeGrowsWithTheLabLevel() {
        assertThat(LIMITS.maxRp(0)).isEqualTo(1_000_000);
        assertThat(LIMITS.maxRp(4)).isEqualTo(5_000_000);
        LIMITS.requireWithin(100_000, 0);
        LIMITS.requireWithin(2_000_000, 1);
        assertThatThrownBy(() -> LIMITS.requireWithin(99_999, 4)).isInstanceOf(LabAmountOutOfRangeException.class)
                .hasFieldOrPropertyWithValue("code", "research.lab_amount_out_of_range");
        assertThatThrownBy(() -> LIMITS.requireWithin(1_000_001, 0)).isInstanceOfSatisfying(
                LabAmountOutOfRangeException.class, e -> assertThat(e.maxRp()).isEqualTo(1_000_000));
    }

    @Test
    void aConversionAsksForTheRpThenTheCash() {
        LabConversion c = LabConversion.request(ID, PLAYER, DAY, 400_000, 0, LIMITS, NOW);

        assertThat(c.ratePerMille()).isEqualTo(922);
        assertThat(c.cash()).isEqualTo(368_800);
        assertThat(c.status()).isEqualTo(LabStatus.PAYMENT_PENDING);
        assertThat(c.pullDomainEvents()).singleElement().isInstanceOfSatisfying(LabDebitRequested.class, e -> {
            assertThat(e.rp()).isEqualTo(400_000);
            assertThat(e.requestId()).isEqualTo(new RequestId(UUID.fromString("c03a1260-a208-5bf5-b474-289b50ec46f9")));
        });

        assertThat(c.confirmDebit(c.debitRequestId(), NOW)).isEqualTo(PaymentOutcome.APPLIED);
        assertThat(c.status()).isEqualTo(LabStatus.CREDIT_PENDING);
        assertThat(c.pullDomainEvents()).singleElement().isInstanceOfSatisfying(LabCreditRequested.class, e -> {
            assertThat(e.cash()).isEqualTo(368_800);
            assertThat(e.requestId()).isEqualTo(ResearchRequestIds.labCredit(ID));
        });
        assertThat(c.confirmDebit(c.debitRequestId(), NOW)).as("repeat").isEqualTo(PaymentOutcome.NO_CHANGE);

        assertThat(c.confirmCredit(c.creditRequestId(), NOW.plusSeconds(1))).isEqualTo(PaymentOutcome.APPLIED);
        assertThat(c.status()).isEqualTo(LabStatus.COMPLETED);
        assertThat(c.completedAt()).contains(NOW.plusSeconds(1));
        assertThat(c.confirmCredit(c.creditRequestId(), NOW)).isEqualTo(PaymentOutcome.NO_CHANGE);
    }

    @Test
    void aRejectedDebitCancelsTheConversion() {
        LabConversion c = LabConversion.request(ID, PLAYER, DAY, 400_000, 0, LIMITS, NOW);
        assertThat(c.rejectDebit(c.debitRequestId(), "wallet.insufficient_funds", NOW)).isEqualTo(PaymentOutcome.REJECTED);
        assertThat(c.status()).isEqualTo(LabStatus.CANCELLED);
        assertThat(c.countsTowardDailyLimit()).isFalse();
        assertThat(c.cancelReason()).contains("wallet.insufficient_funds");
    }

    @Test
    void anOverdueDebitCancelsAndALateOneIsRefundedOnce() {
        LabConversion c = LabConversion.request(ID, PLAYER, DAY, 400_000, 0, LIMITS, NOW);
        c.pullDomainEvents();
        assertThat(c.cancelIfPaymentOverdue(NOW.plus(TIMEOUT).minusMillis(1), TIMEOUT)).isFalse();
        assertThat(c.cancelIfPaymentOverdue(NOW.plus(TIMEOUT), TIMEOUT)).isTrue();
        assertThat(c.cancelReason()).contains(LabConversion.PAYMENT_TIMEOUT);

        assertThat(c.confirmDebit(c.debitRequestId(), NOW.plus(TIMEOUT))).isEqualTo(PaymentOutcome.REFUND_REQUESTED);
        assertThat(c.pullDomainEvents()).singleElement().isInstanceOfSatisfying(LabRefundRequested.class, e -> {
            assertThat(e.rp()).isEqualTo(400_000);
            assertThat(e.refundRequestId()).isEqualTo(ResearchRequestIds.labRefund(ID));
        });
        assertThat(c.confirmDebit(c.debitRequestId(), NOW.plus(TIMEOUT))).isEqualTo(PaymentOutcome.NO_CHANGE);
        assertThat(c.status()).isEqualTo(LabStatus.CANCELLED);
    }

    @Test
    void anAnswerToAnotherRequestIsAnError() {
        LabConversion c = LabConversion.request(ID, PLAYER, DAY, 400_000, 0, LIMITS, NOW);
        assertThatThrownBy(() -> c.confirmCredit(c.debitRequestId(), NOW)).isInstanceOf(InvariantViolationException.class);
        assertThatThrownBy(() -> c.confirmDebit(c.creditRequestId(), NOW)).isInstanceOf(InvariantViolationException.class);
    }

    @Test
    void anAmountOutsideTheRangeIsRefusedUpFront() {
        assertThatThrownBy(() -> LabConversion.request(ID, PLAYER, DAY, 1_500_000, 0, LIMITS, NOW))
                .isInstanceOf(LabAmountOutOfRangeException.class);
        LabConversion big = LabConversion.request(ID, PLAYER, DAY, 1_500_000, 1, LIMITS, NOW);
        assertThat(big.rp()).isEqualTo(1_500_000);
    }
}
