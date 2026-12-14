package com.airlinemanager.banking.domain.model;

import com.airlinemanager.banking.domain.event.DisbursementRequested;
import com.airlinemanager.banking.domain.event.InstallmentRequested;
import com.airlinemanager.banking.domain.event.LoanDefaulted;
import com.airlinemanager.banking.domain.event.LoanDisbursed;
import com.airlinemanager.banking.domain.event.LoanInstallmentMissed;
import com.airlinemanager.banking.domain.event.LoanInstallmentPaid;
import com.airlinemanager.banking.domain.event.LoanRepaid;
import com.airlinemanager.banking.domain.event.LoanTermsChanged;
import com.airlinemanager.banking.domain.event.RefundRequested;
import com.airlinemanager.banking.domain.event.RepaymentRequested;
import com.airlinemanager.banking.domain.exception.AmountOverLimitException;
import com.airlinemanager.banking.domain.exception.BankLockedException;
import com.airlinemanager.banking.domain.exception.DefaultedException;
import com.airlinemanager.banking.domain.exception.InvalidAmountException;
import com.airlinemanager.banking.domain.exception.InvalidTermException;
import com.airlinemanager.banking.domain.exception.LoanNotActiveException;
import com.airlinemanager.banking.domain.exception.PaymentPendingException;
import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.domaincore.InvariantViolationException;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import static com.airlinemanager.banking.domain.model.BankFixtures.HARBOUR;
import static com.airlinemanager.banking.domain.model.BankFixtures.MINIBANK;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LoanTest {

    private static final PlayerId PLAYER = PlayerId.of("22222222-2222-2222-2222-222222222222");
    private static final Instant NOW = Instant.parse("2026-05-01T10:00:00Z");
    private static final Instant GAME = Instant.parse("2031-01-01T00:00:00Z");
    private static final Duration WEEK = LoanRules.GAME_WEEK;
    private static final Duration DAY = LoanRules.GAME_DAY;
    private static final Duration TIMEOUT = Duration.ofMinutes(2);
    private static final BorrowerStanding FREE = new BorrowerStanding(true, 0, false);

    /** 100,000 over 8 weeks at 1080 bp: total 101,661, weekly 12,708. */
    private static Loan taken() {
        return Loan.take(LoanId.newId(), PLAYER, MINIBANK, LoanQuote.of(MINIBANK, 1000, 100_000, 8), FREE, NOW);
    }

    private static Loan active() {
        Loan loan = taken();
        loan.applyAnswer(WalletAnswer.CREDITED, loan.disburseRequestId(), GAME, NOW);
        loan.pullDomainEvents();
        return loan;
    }

    private static RequestId charge(Loan loan, Instant gameNow) {
        assertThat(loan.requestInstallment(gameNow, NOW)).isTrue();
        return loan.pendingRequestId().orElseThrow();
    }

    private static <T extends DomainEvent> T only(Loan loan, Class<T> type) {
        List<DomainEvent> events = loan.pullDomainEvents();
        assertThat(events).hasAtLeastOneElementOfType(type);
        return events.stream().filter(type::isInstance).map(type::cast).findFirst().orElseThrow();
    }

    // --- taking ----------------------------------------------------------------------------------------

    @Test
    void takingRecordsThePendingLoanAndTheDisbursementCredit() {
        Loan loan = taken();
        assertThat(loan.status()).isEqualTo(LoanStatus.PENDING_DISBURSEMENT);
        assertThat(loan.remaining()).isEqualTo(101_661);
        assertThat(loan.weeksLeft()).isEqualTo(8);
        assertThat(loan.disburseRequestId()).isEqualTo(LoanRequestIds.disbursement(loan.id()));
        assertThat(loan.pendingKind()).contains(PaymentKind.DISBURSEMENT);
        DisbursementRequested e = only(loan, DisbursementRequested.class);
        assertThat(e.amount()).isEqualTo(100_000);
        assertThat(e.requestId()).isEqualTo(loan.disburseRequestId());
    }

    @Test
    void lockedBankIsRefused() {
        assertThatThrownBy(() -> Loan.take(LoanId.newId(), PLAYER, HARBOUR, LoanQuote.of(HARBOUR, 700, 50_000, 4),
                new BorrowerStanding(false, 0, false), NOW)).isInstanceOf(BankLockedException.class);
    }

    @Test
    void defaultedPlayerCannotBorrow() {
        assertThatThrownBy(() -> Loan.take(LoanId.newId(), PLAYER, MINIBANK, LoanQuote.of(MINIBANK, 900, 50_000, 4),
                new BorrowerStanding(true, 0, true), NOW)).isInstanceOf(DefaultedException.class);
    }

    @Test
    void limitCountsWhatIsOutstandingAtTheBank() {
        LoanQuote quote = LoanQuote.of(MINIBANK, 900, 500_000, 4);
        assertThat(Loan.take(LoanId.newId(), PLAYER, MINIBANK, quote, new BorrowerStanding(true, 1_500_000, false),
                NOW).principal()).isEqualTo(500_000);
        assertThatThrownBy(() -> Loan.take(LoanId.newId(), PLAYER, MINIBANK, quote,
                new BorrowerStanding(true, 1_500_001, false), NOW))
                .isInstanceOf(AmountOverLimitException.class)
                .hasMessageContaining("499999");
    }

    @Test
    void standingSumsOnlyNonClosedLoansAtThatBank() {
        Loan open = active();
        Loan pending = taken();
        BorrowerStanding s = BorrowerStanding.of(MINIBANK, false, List.of(open, pending));
        assertThat(s.bankUnlocked()).isTrue(); // starter bank
        assertThat(s.outstandingAtBank()).isEqualTo(2 * 101_661);
        assertThat(BorrowerStanding.of(HARBOUR, false, List.of(open)).outstandingAtBank()).isZero();
        assertThat(BorrowerStanding.of(HARBOUR, false, List.of(open)).bankUnlocked()).isFalse();
    }

    // --- disbursement ------------------------------------------------------------------------------------

    @Test
    void creditActivatesTheLoanAndSchedulesTheFirstInstallmentOneGameWeekLater() {
        Loan loan = taken();
        loan.pullDomainEvents();
        assertThat(loan.applyAnswer(WalletAnswer.CREDITED, loan.disburseRequestId(), GAME, NOW))
                .isEqualTo(AnswerOutcome.DISBURSED);
        assertThat(loan.status()).isEqualTo(LoanStatus.ACTIVE);
        assertThat(loan.nextAttemptAt()).contains(GAME.plus(WEEK));
        assertThat(loan.pendingKind()).isEmpty();
        LoanDisbursed e = only(loan, LoanDisbursed.class);
        assertThat(e.weeklyPayment()).isEqualTo(12_708);
        assertThat(e.total()).isEqualTo(101_661);
        // a repeat changes nothing
        assertThat(loan.applyAnswer(WalletAnswer.CREDITED, loan.disburseRequestId(), GAME, NOW))
                .isEqualTo(AnswerOutcome.NO_CHANGE);
        assertThat(loan.pullDomainEvents()).isEmpty();
    }

    @Test
    void foreignRequestIdIsAnInvariantViolation() {
        Loan loan = active();
        assertThatThrownBy(() -> loan.applyAnswer(WalletAnswer.DEBITED, new RequestId(java.util.UUID.randomUUID()), GAME, NOW))
                .isInstanceOf(InvariantViolationException.class);
        assertThat(loan.ownsRequest(loan.disburseRequestId())).isTrue();
    }

    // --- installments ------------------------------------------------------------------------------------

    @Test
    void noInstallmentBeforeTheDueGameInstant() {
        Loan loan = active();
        assertThat(loan.requestInstallment(GAME.plus(WEEK).minusSeconds(1), NOW)).isFalse();
        assertThat(loan.requestInstallment(GAME.plus(WEEK), NOW)).isTrue();
        // one in flight: not due again
        assertThat(loan.requestInstallment(GAME.plus(WEEK.multipliedBy(2)), NOW)).isFalse();
    }

    @Test
    void paidInstallmentsRunTheScheduleAndTheLastPaysTheExactRemainder() {
        Loan loan = active();
        Instant due = GAME.plus(WEEK);
        for (int week = 1; week <= 7; week++) {
            RequestId id = charge(loan, due);
            InstallmentRequested req = only(loan, InstallmentRequested.class);
            assertThat(req.amount()).isEqualTo(12_708);
            assertThat(loan.applyAnswer(WalletAnswer.DEBITED, id, due, NOW)).isEqualTo(AnswerOutcome.INSTALLMENT_PAID);
            LoanInstallmentPaid paid = only(loan, LoanInstallmentPaid.class);
            assertThat(paid.remaining()).isEqualTo(101_661 - week * 12_708L);
            due = due.plus(WEEK);
            assertThat(loan.nextAttemptAt()).contains(due);
        }
        assertThat(loan.weeksLeft()).isEqualTo(1);
        RequestId last = charge(loan, due);
        assertThat(only(loan, InstallmentRequested.class).amount()).isEqualTo(101_661 - 7 * 12_708L); // 12,705
        assertThat(loan.applyAnswer(WalletAnswer.DEBITED, last, due, NOW)).isEqualTo(AnswerOutcome.REPAID);
        assertThat(loan.status()).isEqualTo(LoanStatus.CLOSED);
        assertThat(loan.remaining()).isZero();
        assertThat(loan.outstanding()).isZero();
        assertThat(loan.pullDomainEvents()).hasAtLeastOneElementOfType(LoanRepaid.class);
    }

    @Test
    void repeatedDebitAnswerIsIgnored() {
        Loan loan = active();
        RequestId id = charge(loan, GAME.plus(WEEK));
        loan.applyAnswer(WalletAnswer.DEBITED, id, GAME, NOW);
        long remaining = loan.remaining();
        loan.pullDomainEvents();
        assertThat(loan.applyAnswer(WalletAnswer.DEBITED, id, GAME, NOW)).isEqualTo(AnswerOutcome.NO_CHANGE);
        assertThat(loan.applyAnswer(WalletAnswer.DEBIT_REJECTED, id, GAME, NOW)).isEqualTo(AnswerOutcome.NO_CHANGE);
        assertThat(loan.remaining()).isEqualTo(remaining);
        assertThat(loan.pullDomainEvents()).isEmpty();
    }

    @Test
    void missedInstallmentAddsAFivePercentPenaltyAndRetriesTheNextGameDay() {
        Loan loan = active();
        Instant due = GAME.plus(WEEK);
        RequestId id = charge(loan, due);
        loan.pullDomainEvents();
        assertThat(loan.applyAnswer(WalletAnswer.DEBIT_REJECTED, id, due, NOW))
                .isEqualTo(AnswerOutcome.INSTALLMENT_MISSED);
        LoanInstallmentMissed missed = only(loan, LoanInstallmentMissed.class);
        assertThat(missed.penalty()).isEqualTo(635); // floor(12,708 × 5 / 100)
        assertThat(missed.consecutiveMisses()).isEqualTo(1);
        assertThat(loan.remaining()).isEqualTo(101_661 + 635);
        assertThat(loan.weeksLeft()).isEqualTo(8);
        assertThat(loan.nextAttemptAt()).contains(due.plus(DAY));
        assertThat(loan.requestInstallment(due.plus(DAY).minusSeconds(1), NOW)).isFalse();
        RequestId retry = charge(loan, due.plus(DAY));
        assertThat(retry).isNotEqualTo(id).isEqualTo(LoanRequestIds.installment(loan.id(), 2));
        // paying the retry resets the misses and keeps the weekly schedule
        loan.applyAnswer(WalletAnswer.DEBITED, retry, due.plus(DAY), NOW);
        assertThat(loan.consecutiveMisses()).isZero();
        assertThat(loan.nextAttemptAt()).contains(due.plus(WEEK));
    }

    @Test
    void threeConsecutiveMissesDefaultTheLoan() {
        Loan loan = active();
        Instant at = GAME.plus(WEEK);
        for (int miss = 1; miss <= 3; miss++) {
            RequestId id = charge(loan, at);
            AnswerOutcome outcome = loan.applyAnswer(WalletAnswer.DEBIT_REJECTED, id, at, NOW);
            assertThat(outcome).isEqualTo(miss < 3 ? AnswerOutcome.INSTALLMENT_MISSED : AnswerOutcome.DEFAULTED);
            at = at.plus(DAY);
        }
        assertThat(loan.status()).isEqualTo(LoanStatus.DEFAULTED);
        assertThat(loan.defaultedAt()).contains(NOW);
        LoanDefaulted defaulted = loan.pullDomainEvents().stream().filter(LoanDefaulted.class::isInstance)
                .map(LoanDefaulted.class::cast).findFirst().orElseThrow();
        assertThat(defaulted.remaining()).isEqualTo(loan.remaining());
        // no more automatic installments; a new loan is refused while defaulted
        assertThat(loan.requestInstallment(at.plus(WEEK), NOW)).isFalse();
        assertThat(BorrowerStanding.of(MINIBANK, true, List.of(loan)).hasDefaultedLoan()).isTrue();
    }

    @Test
    void defaultedLoanCanBeRepaidInFull() {
        Loan loan = active();
        Instant at = GAME.plus(WEEK);
        for (int miss = 1; miss <= 3; miss++) {
            loan.applyAnswer(WalletAnswer.DEBIT_REJECTED, charge(loan, at), at, NOW);
            at = at.plus(DAY);
        }
        RequestId repay = loan.requestRepayment(null, NOW);
        assertThat(loan.applyAnswer(WalletAnswer.DEBITED, repay, at, NOW)).isEqualTo(AnswerOutcome.REPAID);
        assertThat(loan.status()).isEqualTo(LoanStatus.CLOSED);
    }

    // --- repayments ----------------------------------------------------------------------------------------

    @Test
    void partialRepaymentRecalculatesTheWeeklyPayment() {
        Loan loan = active();
        RequestId id = loan.requestRepayment(41_661L, NOW);
        assertThat(only(loan, RepaymentRequested.class).amount()).isEqualTo(41_661);
        assertThat(loan.applyAnswer(WalletAnswer.DEBITED, id, GAME, NOW)).isEqualTo(AnswerOutcome.REPAYMENT_PAID);
        assertThat(loan.remaining()).isEqualTo(60_000);
        assertThat(loan.weeksLeft()).isEqualTo(8);
        assertThat(loan.weeklyPayment()).isEqualTo(7_500);
        assertThat(loan.repayments().get(0).status()).isEqualTo(RepaymentStatus.PAID);
    }

    @Test
    void repayAllClosesTheLoan() {
        Loan loan = active();
        RequestId id = loan.requestRepayment(null, NOW);
        assertThat(loan.repayments().get(0).amount()).isEqualTo(101_661);
        assertThat(loan.repayments().get(0).full()).isTrue();
        assertThat(loan.applyAnswer(WalletAnswer.DEBITED, id, GAME, NOW)).isEqualTo(AnswerOutcome.REPAID);
        assertThat(loan.status()).isEqualTo(LoanStatus.CLOSED);
    }

    @Test
    void rejectedRepaymentChangesNothingButFreesTheLoan() {
        Loan loan = active();
        RequestId id = loan.requestRepayment(1_000L, NOW);
        assertThat(loan.applyAnswer(WalletAnswer.DEBIT_REJECTED, id, GAME, NOW))
                .isEqualTo(AnswerOutcome.REPAYMENT_REJECTED);
        assertThat(loan.remaining()).isEqualTo(101_661);
        assertThat(loan.pendingKind()).isEmpty();
        assertThat(loan.repayments().get(0).status()).isEqualTo(RepaymentStatus.REJECTED);
    }

    @Test
    void repaymentAmountMustBeWithinTheRemainder() {
        Loan loan = active();
        assertThatThrownBy(() -> loan.requestRepayment(0L, NOW)).isInstanceOf(InvalidAmountException.class);
        assertThatThrownBy(() -> loan.requestRepayment(101_662L, NOW)).isInstanceOf(InvalidAmountException.class);
    }

    @Test
    void onlyOneMoneyRequestAtATime() {
        Loan loan = active();
        loan.requestRepayment(1_000L, NOW);
        assertThatThrownBy(() -> loan.requestRepayment(1_000L, NOW)).isInstanceOf(PaymentPendingException.class);
        assertThatThrownBy(() -> loan.shorten(1, NOW)).isInstanceOf(PaymentPendingException.class);
        assertThat(loan.requestInstallment(GAME.plus(WEEK), NOW)).isFalse();
    }

    @Test
    void pendingDisbursementCannotBeRepaid() {
        assertThatThrownBy(() -> taken().requestRepayment(null, NOW)).isInstanceOf(LoanNotActiveException.class);
    }

    // --- shorten ----------------------------------------------------------------------------------------------

    @Test
    void shorteningRaisesTheWeeklyPaymentAndKeepsAtLeastOneWeek() {
        Loan loan = active();
        loan.shorten(4, NOW);
        assertThat(loan.weeksLeft()).isEqualTo(4);
        assertThat(loan.weeklyPayment()).isEqualTo(25_416); // ceil(101,661 / 4)
        assertThat(loan.annualRateBp()).isEqualTo(1080);
        loan.shorten(3, NOW);
        assertThat(loan.weeksLeft()).isEqualTo(1);
        assertThat(loan.weeklyPayment()).isEqualTo(101_661);
        assertThatThrownBy(() -> loan.shorten(1, NOW)).isInstanceOf(InvalidTermException.class);
        assertThatThrownBy(() -> active().shorten(0, NOW)).isInstanceOf(InvalidTermException.class);
        assertThatThrownBy(() -> active().shorten(8, NOW)).isInstanceOf(InvalidTermException.class);
    }

    // --- extend (round 10 brief, B2) ---------------------------------------------------------------------------

    @Test
    void extendingAddsTheChargesOfTheExtraWeeksAndLowersTheWeeklyPayment() {
        Loan loan = active();
        loan.extend(4, MINIBANK.longestTermWeeks(), NOW);
        // extra = ceil(101,661 × 1,080 × 4 / 520,000) = ceil(844.57) = 845
        assertThat(loan.charges()).isEqualTo(1_661 + 845);
        assertThat(loan.total()).isEqualTo(102_506);
        assertThat(loan.total()).isEqualTo(loan.principal() + loan.charges());
        assertThat(loan.remaining()).isEqualTo(102_506);
        assertThat(loan.weeksLeft()).isEqualTo(12);
        assertThat(loan.weeklyPayment()).isEqualTo(8_543); // ceil(102,506 / 12)
        assertThat(loan.annualRateBp()).isEqualTo(1080);
        LoanTermsChanged changed = only(loan, LoanTermsChanged.class);
        assertThat(changed.reason()).isEqualTo(LoanTermsChangeReason.EXTEND);
        assertThat(changed.weeklyPayment()).isEqualTo(8_543);
        assertThat(changed.weeksLeft()).isEqualTo(12);
        assertThat(changed.remaining()).isEqualTo(102_506);
        assertThat(changed.changedAt()).isEqualTo(NOW);
    }

    @Test
    void extensionChargesRoundUp() {
        assertThat(LoanRules.extensionCharges(520_000, 10_000, 1)).isEqualTo(10_000); // exact
        assertThat(LoanRules.extensionCharges(520_001, 10_000, 1)).isEqualTo(10_001); // 10,000.02 up
        assertThat(LoanRules.extensionCharges(1, 1, 1)).isEqualTo(1);
        assertThat(LoanRules.extensionCharges(0, 1080, 4)).isZero();
        assertThat(LoanRules.extensionCharges(100_000, 0, 4)).isZero();
    }

    @Test
    void anExtensionMayReachButNotPassTheLongestTerm() {
        assertThat(MINIBANK.longestTermWeeks()).isEqualTo(12);
        assertThat(HARBOUR.longestTermWeeks()).isEqualTo(26);
        Loan loan = active(); // 8 weeks left
        assertThatThrownBy(() -> loan.extend(5, 12, NOW)).isInstanceOf(InvalidTermException.class);
        assertThatThrownBy(() -> loan.extend(0, 12, NOW)).isInstanceOf(InvalidTermException.class);
        assertThatThrownBy(() -> loan.extend(-1, 12, NOW)).isInstanceOf(InvalidTermException.class);
        assertThat(loan.pullDomainEvents()).isEmpty();
        assertThat(loan.weeksLeft()).isEqualTo(8);
        loan.extend(4, 12, NOW);
        assertThat(loan.weeksLeft()).isEqualTo(12);
        assertThatThrownBy(() -> loan.extend(1, 12, NOW)).isInstanceOf(InvalidTermException.class);
    }

    @Test
    void anExtensionNeedsAnActiveLoanWithNothingPending() {
        assertThatThrownBy(() -> taken().extend(1, 12, NOW)).isInstanceOf(LoanNotActiveException.class);
        Loan pending = active();
        pending.requestRepayment(10_000L, NOW);
        assertThatThrownBy(() -> pending.extend(1, 12, NOW)).isInstanceOf(PaymentPendingException.class);
        Loan defaulted = active();
        Instant at = GAME.plus(WEEK);
        for (int miss = 1; miss <= 3; miss++) {
            defaulted.applyAnswer(WalletAnswer.DEBIT_REJECTED, charge(defaulted, at), at, NOW);
            at = at.plus(DAY);
        }
        assertThat(defaulted.status()).isEqualTo(LoanStatus.DEFAULTED);
        assertThatThrownBy(() -> defaulted.extend(1, 12, NOW)).isInstanceOf(LoanNotActiveException.class);
        Loan closed = active();
        RequestId all = closed.requestRepayment(null, NOW);
        closed.applyAnswer(WalletAnswer.DEBITED, all, GAME, NOW);
        assertThatThrownBy(() -> closed.extend(1, 12, NOW)).isInstanceOf(LoanNotActiveException.class);
    }

    // --- LoanTermsChanged (round 9 brief, B2) ------------------------------------------------------------------

    @Test
    void partialRepaymentRecordsLoanTermsChangedWithReasonRepayment() {
        Loan loan = active();
        RequestId id = loan.requestRepayment(41_661L, NOW);
        loan.pullDomainEvents();
        Instant answeredAt = NOW.plusSeconds(5);
        loan.applyAnswer(WalletAnswer.DEBITED, id, GAME, answeredAt);
        LoanTermsChanged changed = only(loan, LoanTermsChanged.class);
        assertThat(changed.reason()).isEqualTo(LoanTermsChangeReason.REPAYMENT);
        assertThat(changed.weeklyPayment()).isEqualTo(7_500);
        assertThat(changed.weeksLeft()).isEqualTo(8);
        assertThat(changed.remaining()).isEqualTo(60_000);
        assertThat(changed.changedAt()).isEqualTo(answeredAt);
        assertThat(changed.loanId()).isEqualTo(loan.id());
        assertThat(changed.playerId()).isEqualTo(PLAYER);
    }

    @Test
    void shorteningRecordsLoanTermsChangedWithReasonShorten() {
        Loan loan = active();
        loan.shorten(4, NOW);
        LoanTermsChanged changed = only(loan, LoanTermsChanged.class);
        assertThat(changed.reason()).isEqualTo(LoanTermsChangeReason.SHORTEN);
        assertThat(changed.weeklyPayment()).isEqualTo(25_416);
        assertThat(changed.weeksLeft()).isEqualTo(4);
        assertThat(changed.remaining()).isEqualTo(101_661);
    }

    @Test
    void installmentsPenaltiesAndFullRepaymentDoNotRecordLoanTermsChanged() {
        Loan loan = active();
        Instant due = GAME.plus(WEEK);
        loan.applyAnswer(WalletAnswer.DEBITED, charge(loan, due), due, NOW);
        assertThat(loan.pullDomainEvents()).noneMatch(LoanTermsChanged.class::isInstance);
        loan.applyAnswer(WalletAnswer.DEBIT_REJECTED, charge(loan, due.plus(WEEK)), due.plus(WEEK), NOW);
        assertThat(loan.pullDomainEvents()).noneMatch(LoanTermsChanged.class::isInstance);
        loan.applyAnswer(WalletAnswer.DEBITED, loan.requestRepayment(null, NOW), due.plus(WEEK), NOW);
        assertThat(loan.pullDomainEvents()).noneMatch(LoanTermsChanged.class::isInstance)
                .hasAtLeastOneElementOfType(LoanRepaid.class);
    }

    // --- timeouts ------------------------------------------------------------------------------------------

    @Test
    void unansweredDisbursementIsResentWithTheSameIdAtMostFiveTimes() {
        Loan loan = taken();
        loan.pullDomainEvents();
        Instant t = NOW;
        assertThat(loan.timeOutPayment(t.plus(TIMEOUT).minusSeconds(1), TIMEOUT, GAME)).isEqualTo(TimeoutOutcome.NONE);
        for (int i = 1; i <= 5; i++) {
            t = t.plus(TIMEOUT);
            assertThat(loan.timeOutPayment(t, TIMEOUT, GAME)).isEqualTo(TimeoutOutcome.DISBURSEMENT_RESENT);
            assertThat(only(loan, DisbursementRequested.class).requestId()).isEqualTo(loan.disburseRequestId());
        }
        assertThat(loan.timeOutPayment(t.plus(TIMEOUT), TIMEOUT, GAME)).isEqualTo(TimeoutOutcome.NONE);
        assertThat(loan.applyAnswer(WalletAnswer.CREDITED, loan.disburseRequestId(), GAME, NOW))
                .isEqualTo(AnswerOutcome.DISBURSED);
    }

    @Test
    void timedOutInstallmentHasNoPenaltyAndALateDebitIsRefundedOnce() {
        Loan loan = active();
        Instant due = GAME.plus(WEEK);
        RequestId id = charge(loan, due);
        assertThat(loan.timeOutPayment(NOW.plus(TIMEOUT), TIMEOUT, due)).isEqualTo(TimeoutOutcome.INSTALLMENT_TIMED_OUT);
        assertThat(loan.remaining()).isEqualTo(101_661);
        assertThat(loan.consecutiveMisses()).isZero();
        assertThat(loan.nextAttemptAt()).contains(due.plus(DAY));
        loan.pullDomainEvents();
        assertThat(loan.applyAnswer(WalletAnswer.DEBITED, id, due, NOW)).isEqualTo(AnswerOutcome.REFUND_REQUESTED);
        RefundRequested refund = only(loan, RefundRequested.class);
        assertThat(refund.amount()).isEqualTo(12_708);
        assertThat(refund.refundRequestId()).isEqualTo(LoanRequestIds.refund(loan.id(), id));
        assertThat(loan.applyAnswer(WalletAnswer.DEBITED, id, due, NOW)).isEqualTo(AnswerOutcome.NO_CHANGE);
        assertThat(loan.remaining()).isEqualTo(101_661);
    }

    @Test
    void timedOutRepaymentIsCancelledAndALateDebitRefunded() {
        Loan loan = active();
        RequestId id = loan.requestRepayment(5_000L, NOW);
        assertThat(loan.timeOutPayment(NOW.plus(TIMEOUT), TIMEOUT, GAME)).isEqualTo(TimeoutOutcome.REPAYMENT_CANCELLED);
        assertThat(loan.repayments().get(0).status()).isEqualTo(RepaymentStatus.CANCELLED);
        assertThat(loan.repayments().get(0).cancelReason()).contains(Loan.PAYMENT_TIMEOUT);
        assertThat(loan.applyAnswer(WalletAnswer.DEBITED, id, GAME, NOW)).isEqualTo(AnswerOutcome.REFUND_REQUESTED);
        assertThat(loan.remaining()).isEqualTo(101_661);
    }
}
