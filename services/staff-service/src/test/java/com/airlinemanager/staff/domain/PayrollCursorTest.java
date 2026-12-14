package com.airlinemanager.staff.domain;

import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.staff.domain.event.PayrollPaymentRequested;
import com.airlinemanager.staff.domain.model.AnswerOutcome;
import com.airlinemanager.staff.domain.model.PayrollCursor;
import com.airlinemanager.staff.domain.model.PayrollDay;
import com.airlinemanager.staff.domain.model.PayrollDayStatus;
import com.airlinemanager.staff.domain.model.PlayerId;
import com.airlinemanager.staff.domain.model.StaffRequestIds;
import com.airlinemanager.staff.domain.model.WalletAnswer;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PayrollCursorTest {

    static final PlayerId PLAYER = PlayerId.of("66666666-6666-6666-6666-666666666666");
    static final PlayerId OTHER = PlayerId.of("77777777-7777-7777-7777-777777777777");
    static final Instant NOW = Instant.parse("2026-12-14T10:00:00Z");
    static final LocalDate MONDAY = LocalDate.parse("2031-01-06");

    @Test
    void theFirstDayPaidIsTheDayTheWorkforceStarted() {
        PayrollCursor cursor = PayrollCursor.start(PLAYER, Optional.of(MONDAY));
        assertThat(cursor.nextDay(MONDAY.minusDays(1))).isEmpty(); // Monday not over yet
        assertThat(cursor.nextDay(MONDAY)).contains(MONDAY);
        PayrollCursor unknown = PayrollCursor.start(PLAYER, Optional.empty());
        assertThat(unknown.nextDay(MONDAY.plusDays(5))).contains(MONDAY.plusDays(5));
    }

    @Test
    void aDayIsDebitedWithTheDeterministicRequestId() {
        PayrollCursor cursor = PayrollCursor.start(PLAYER, Optional.of(MONDAY));
        PayrollDay day = cursor.payNext(MONDAY, 3_840, NOW).orElseThrow();
        assertThat(day.gameDay()).isEqualTo(MONDAY);
        assertThat(day.amount()).isEqualTo(3_840);
        assertThat(day.status()).isEqualTo(PayrollDayStatus.PENDING);
        assertThat(day.requestId()).isEqualTo(StaffRequestIds.payroll(PLAYER, MONDAY));
        assertThat(cursor.lastPaidGameDay()).contains(MONDAY);
        assertThat(cursor.pullDomainEvents()).singleElement().isInstanceOfSatisfying(PayrollPaymentRequested.class,
                e -> {
                    assertThat(e.amount()).isEqualTo(3_840);
                    assertThat(e.gameDay()).isEqualTo(MONDAY);
                    assertThat(e.requestId()).isEqualTo(day.requestId());
                });
        assertThat(cursor.payNext(MONDAY, 3_840, NOW)).isEmpty(); // paid once
        assertThat(StaffRequestIds.payroll(PLAYER, MONDAY)).isNotEqualTo(StaffRequestIds.payroll(OTHER, MONDAY))
                .isNotEqualTo(StaffRequestIds.payroll(PLAYER, MONDAY.plusDays(1)));
    }

    @Test
    void aZeroDayAdvancesWithoutADebit() {
        PayrollCursor cursor = PayrollCursor.start(PLAYER, Optional.of(MONDAY));
        assertThat(cursor.payNext(MONDAY, 0, NOW)).isEmpty();
        assertThat(cursor.lastPaidGameDay()).contains(MONDAY);
        assertThat(cursor.pullDomainEvents()).isEmpty();
    }

    @Test
    void atMostOneOlderDayIsCaughtUp() {
        PayrollCursor cursor = PayrollCursor.start(PLAYER, Optional.of(MONDAY));
        LocalDate friday = MONDAY.plusDays(4);
        assertThat(cursor.nextDay(friday)).contains(friday.minusDays(1));
        assertThat(cursor.skippedBefore(friday.minusDays(1))).isEqualTo(3); // Mon, Tue, Wed skipped (from Sunday)
        cursor.payNext(friday, 100, NOW);
        assertThat(cursor.nextDay(friday)).contains(friday);
        cursor.payNext(friday, 100, NOW);
        assertThat(cursor.nextDay(friday)).isEmpty();
    }

    @Test
    void aRejectedDayIsCarriedIntoTheNext() {
        PayrollCursor cursor = PayrollCursor.start(PLAYER, Optional.of(MONDAY));
        PayrollDay monday = cursor.payNext(MONDAY, 3_840, NOW).orElseThrow();
        assertThat(cursor.applyAnswer(monday, WalletAnswer.DEBIT_REJECTED, NOW)).isEqualTo(AnswerOutcome.PAYROLL_CARRIED);
        assertThat(monday.status()).isEqualTo(PayrollDayStatus.REJECTED);
        assertThat(cursor.carriedUnpaid()).isEqualTo(3_840);
        assertThat(cursor.applyAnswer(monday, WalletAnswer.DEBIT_REJECTED, NOW)).isEqualTo(AnswerOutcome.NO_CHANGE);
        assertThat(cursor.carriedUnpaid()).isEqualTo(3_840); // not twice

        PayrollDay tuesday = cursor.payNext(MONDAY.plusDays(1), 4_000, NOW).orElseThrow();
        assertThat(tuesday.amount()).isEqualTo(7_840);
        assertThat(cursor.carriedUnpaid()).isZero();
        assertThat(cursor.applyAnswer(tuesday, WalletAnswer.DEBITED, NOW)).isEqualTo(AnswerOutcome.PAYROLL_PAID);
        assertThat(tuesday.status()).isEqualTo(PayrollDayStatus.PAID);
        assertThat(cursor.applyAnswer(tuesday, WalletAnswer.DEBIT_REJECTED, NOW)).isEqualTo(AnswerOutcome.NO_CHANGE);
        assertThat(cursor.applyAnswer(tuesday, WalletAnswer.CREDITED, NOW)).isEqualTo(AnswerOutcome.NO_CHANGE);
    }

    @Test
    void aCarriedAmountIsRequestedEvenWithoutPayroll() {
        PayrollCursor cursor = PayrollCursor.restore(PLAYER, MONDAY, 500);
        assertThat(cursor.payNext(MONDAY.plusDays(1), 0, NOW)).hasValueSatisfying(d ->
                assertThat(d.amount()).isEqualTo(500));
    }

    @Test
    void anotherPlayersDayIsAnInvariantViolation() {
        PayrollCursor cursor = PayrollCursor.start(PLAYER, Optional.of(MONDAY));
        PayrollDay foreign = PayrollCursor.start(OTHER, Optional.of(MONDAY)).payNext(MONDAY, 10, NOW).orElseThrow();
        assertThatThrownBy(() -> cursor.applyAnswer(foreign, WalletAnswer.DEBITED, NOW))
                .isInstanceOf(InvariantViolationException.class);
    }
}
