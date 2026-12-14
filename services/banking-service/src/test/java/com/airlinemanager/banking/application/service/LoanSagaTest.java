package com.airlinemanager.banking.application.service;

import com.airlinemanager.banking.application.port.in.BankView;
import com.airlinemanager.banking.application.port.in.ChargeInstallmentsUseCase;
import com.airlinemanager.banking.application.port.in.HandleWalletAnswerUseCase.Outcome;
import com.airlinemanager.banking.application.port.in.TakeLoanCommand;
import com.airlinemanager.banking.application.port.in.TimeOutPaymentsUseCase;
import com.airlinemanager.banking.application.port.in.WalletAnswerCommand;
import com.airlinemanager.banking.domain.event.DisbursementRequested;
import com.airlinemanager.banking.domain.event.InstallmentRequested;
import com.airlinemanager.banking.domain.event.LoanDefaulted;
import com.airlinemanager.banking.domain.event.LoanDisbursed;
import com.airlinemanager.banking.domain.event.LoanInstallmentMissed;
import com.airlinemanager.banking.domain.event.LoanInstallmentPaid;
import com.airlinemanager.banking.domain.event.RefundRequested;
import com.airlinemanager.banking.domain.event.RepaymentRequested;
import com.airlinemanager.banking.domain.exception.AmountOverLimitException;
import com.airlinemanager.banking.domain.exception.BankLockedException;
import com.airlinemanager.banking.domain.exception.BankNotFoundException;
import com.airlinemanager.banking.domain.exception.DefaultedException;
import com.airlinemanager.banking.domain.exception.LoanNotFoundException;
import com.airlinemanager.banking.domain.model.AnswerOutcome;
import com.airlinemanager.banking.domain.model.BankId;
import com.airlinemanager.banking.domain.model.DailyRates;
import com.airlinemanager.banking.domain.model.GameClock;
import com.airlinemanager.banking.domain.model.Loan;
import com.airlinemanager.banking.domain.model.LoanId;
import com.airlinemanager.banking.domain.model.LoanStatus;
import com.airlinemanager.banking.domain.model.PlayerId;
import com.airlinemanager.banking.domain.model.RequestId;
import com.airlinemanager.banking.domain.model.WalletAnswer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static com.airlinemanager.banking.domain.model.BankFixtures.HARBOUR;
import static com.airlinemanager.banking.domain.model.BankFixtures.MINIBANK;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** The loan sagas end to end against in-memory fakes: one real minute is one game day (speed 1440). */
class LoanSagaTest {

    private static final PlayerId PLAYER = PlayerId.of("33333333-3333-3333-3333-333333333333");
    private static final PlayerId OTHER = PlayerId.of("44444444-4444-4444-4444-444444444444");
    private static final Instant START = Instant.parse("2026-05-01T10:00:00Z");
    private static final Instant GAME_EPOCH = Instant.parse("2031-01-01T00:00:00Z");
    private static final Duration GAME_WEEK_REAL = Duration.ofMinutes(7);
    private static final Duration GAME_DAY_REAL = Duration.ofMinutes(1);
    private static final Duration TIMEOUT = Duration.ofSeconds(30);

    private final InMemoryFakes.Catalogue catalogue = new InMemoryFakes.Catalogue();
    private final InMemoryFakes.Unlocked unlocked = new InMemoryFakes.Unlocked();
    private final InMemoryFakes.Loans loans = new InMemoryFakes.Loans();
    private final InMemoryFakes.Clocks clocks = new InMemoryFakes.Clocks(
            new GameClock(GAME_EPOCH, START, 1440, START));
    private final InMemoryFakes.Inbox inbox = new InMemoryFakes.Inbox();
    private final InMemoryFakes.Events events = new InMemoryFakes.Events();
    private final InMemoryFakes.MutableClock clock = new InMemoryFakes.MutableClock(START);

    private TakeLoanService take;
    private HandleWalletAnswerService answers;
    private InstallmentService installments;
    private PaymentTimeoutService timeouts;
    private RepayLoanService repay;
    private ShortenLoanService shorten;
    private ExtendLoanService extend;
    private GetLoansService getLoans;
    private GetBanksService getBanks;
    private QuoteLoanService quote;

    @BeforeEach
    void setUp() {
        take = new TakeLoanService(catalogue, unlocked, loans, clocks, events, clock);
        answers = new HandleWalletAnswerService(loans, inbox, events, clocks, clock);
        installments = new InstallmentService(loans, clocks, events, clock);
        timeouts = new PaymentTimeoutService(loans, clocks, events, clock, TIMEOUT);
        repay = new RepayLoanService(loans, events, clock);
        shorten = new ShortenLoanService(loans, events, clock);
        extend = new ExtendLoanService(loans, catalogue, events, clock);
        getLoans = new GetLoansService(loans);
        getBanks = new GetBanksService(catalogue, unlocked, loans, clocks, clock);
        quote = new QuoteLoanService(catalogue, clocks, clock);
    }

    private Loan takeMinibank(long principal, int weeks) {
        return take.take(new TakeLoanCommand(PLAYER, MINIBANK.id(), principal, weeks));
    }

    private Outcome answer(WalletAnswer kind, RequestId requestId) {
        return answers.handle(new WalletAnswerCommand(UUID.randomUUID(), kind, requestId, PLAYER));
    }

    private Loan disbursed(long principal, int weeks) {
        Loan loan = takeMinibank(principal, weeks);
        answer(WalletAnswer.CREDITED, loan.disburseRequestId());
        events.clear();
        return loans.get(loan.id());
    }

    private int runInstallmentJob() {
        int charged = 0;
        for (LoanId id : installments.claimDue(null, ChargeInstallmentsUseCase.MAX_BATCH)) {
            if (installments.chargeNext(id) == ChargeInstallmentsUseCase.Outcome.CHARGED) {
                charged++;
            }
        }
        return charged;
    }

    private RequestId lastInstallmentRequest() {
        List<InstallmentRequested> requested = events.of(InstallmentRequested.class);
        return requested.get(requested.size() - 1).requestId();
    }

    // --- take & disbursement -----------------------------------------------------------------------------

    @Test
    void takingALoanLocksThePlayerAndAsksTheWalletToCreditThePrincipal() {
        Loan loan = takeMinibank(100_000, 8);
        int rate = DailyRates.rateBp(MINIBANK, LocalDate.of(2031, 1, 1)) + 80;
        assertThat(loan.annualRateBp()).isEqualTo(Math.min(rate, 2000));
        assertThat(loan.status()).isEqualTo(LoanStatus.PENDING_DISBURSEMENT);
        assertThat(loans.playerLocks).containsExactly(PLAYER);
        assertThat(events.of(DisbursementRequested.class)).singleElement()
                .satisfies(e -> assertThat(e.amount()).isEqualTo(100_000));
    }

    @Test
    void creditedDisbursementActivatesTheLoanOnce() {
        Loan loan = takeMinibank(100_000, 8);
        events.clear();
        UUID eventId = UUID.randomUUID();
        WalletAnswerCommand credited = new WalletAnswerCommand(eventId, WalletAnswer.CREDITED,
                loan.disburseRequestId(), PLAYER);
        assertThat(answers.handle(credited).applied()).isEqualTo(AnswerOutcome.DISBURSED);
        assertThat(answers.handle(credited).kind()).isEqualTo(Outcome.Kind.DUPLICATE_EVENT);
        assertThat(answer(WalletAnswer.CREDITED, loan.disburseRequestId()).applied()).isEqualTo(AnswerOutcome.NO_CHANGE);
        assertThat(events.of(LoanDisbursed.class)).hasSize(1);
        Loan active = loans.get(loan.id());
        assertThat(active.status()).isEqualTo(LoanStatus.ACTIVE);
        assertThat(active.nextAttemptAt()).contains(GAME_EPOCH.plus(Duration.ofDays(7)));
    }

    @Test
    void answersToOtherRequestsAreIgnored() {
        assertThat(answer(WalletAnswer.DEBITED, new RequestId(UUID.randomUUID())).kind())
                .isEqualTo(Outcome.Kind.UNKNOWN_REQUEST);
        Loan loan = takeMinibank(50_000, 4);
        // a matching request id with another player's answer is not ours
        assertThat(answers.handle(new WalletAnswerCommand(UUID.randomUUID(), WalletAnswer.CREDITED,
                loan.disburseRequestId(), OTHER)).kind()).isEqualTo(Outcome.Kind.UNKNOWN_REQUEST);
        assertThat(loans.get(loan.id()).status()).isEqualTo(LoanStatus.PENDING_DISBURSEMENT);
    }

    @Test
    void lockedBankAndLimitAreRefused() {
        assertThatThrownBy(() -> take.take(new TakeLoanCommand(PLAYER, HARBOUR.id(), 50_000, 4)))
                .isInstanceOf(BankLockedException.class);
        unlocked.unlock(PLAYER, HARBOUR.id(), "GEN-BANK-1", START);
        assertThat(take.take(new TakeLoanCommand(PLAYER, HARBOUR.id(), 50_000, 4)).bankId()).isEqualTo(HARBOUR.id());
        takeMinibank(1_900_000, 4);
        assertThatThrownBy(() -> takeMinibank(1_900_000, 4)).isInstanceOf(AmountOverLimitException.class);
        assertThatThrownBy(() -> take.take(new TakeLoanCommand(PLAYER, new BankId("NOBANK"), 50_000, 4)))
                .isInstanceOf(BankNotFoundException.class);
    }

    // --- installments ---------------------------------------------------------------------------------------

    @Test
    void installmentJobChargesOnlyWhenDueAndOnlyOnce() {
        Loan loan = disbursed(100_000, 8);
        assertThat(runInstallmentJob()).isZero();
        clock.advance(GAME_WEEK_REAL);
        assertThat(runInstallmentJob()).isEqualTo(1);
        assertThat(runInstallmentJob()).isZero(); // one in flight
        assertThat(events.of(InstallmentRequested.class)).singleElement()
                .satisfies(e -> assertThat(e.amount()).isEqualTo(loans.get(loan.id()).weeklyPayment()));
        answer(WalletAnswer.DEBITED, lastInstallmentRequest());
        assertThat(events.of(LoanInstallmentPaid.class)).hasSize(1);
        assertThat(loans.get(loan.id()).weeksLeft()).isEqualTo(7);
        assertThat(runInstallmentJob()).isZero(); // next week not yet
    }

    @Test
    void busyLoanIsSkippedAndChargedOnTheNextRun() {
        Loan loan = disbursed(100_000, 8);
        clock.advance(GAME_WEEK_REAL);
        loans.busy.add(loan.id());
        assertThat(runInstallmentJob()).isZero();
        loans.busy.clear();
        assertThat(installments.chargeNext(loan.id())).isEqualTo(ChargeInstallmentsUseCase.Outcome.CHARGED);
        assertThat(installments.chargeNext(loan.id())).isEqualTo(ChargeInstallmentsUseCase.Outcome.NOT_DUE);
    }

    @Test
    void rejectedDebitIsAMissThatRetriesTheNextGameDayAndThreeDefault() {
        Loan loan = disbursed(100_000, 8);
        clock.advance(GAME_WEEK_REAL);
        for (int miss = 1; miss <= 3; miss++) {
            assertThat(runInstallmentJob()).isEqualTo(1);
            answer(WalletAnswer.DEBIT_REJECTED, lastInstallmentRequest());
            assertThat(runInstallmentJob()).isZero(); // the retry waits a game day
            clock.advance(GAME_DAY_REAL);
        }
        assertThat(events.of(LoanInstallmentMissed.class)).extracting(LoanInstallmentMissed::consecutiveMisses)
                .containsExactly(1, 2, 3);
        assertThat(events.of(LoanDefaulted.class)).hasSize(1);
        assertThat(loans.get(loan.id()).status()).isEqualTo(LoanStatus.DEFAULTED);
        assertThat(runInstallmentJob()).isZero();
        assertThatThrownBy(() -> takeMinibank(10_000, 4)).isInstanceOf(DefaultedException.class);
        assertThat(getBanks.banks(PLAYER)).allSatisfy(v -> assertThat(v.availableToBorrow()).isZero());
    }

    @Test
    void unansweredInstallmentTimesOutAndALateDebitIsRefunded() {
        Loan loan = disbursed(100_000, 8);
        clock.advance(GAME_WEEK_REAL);
        runInstallmentJob();
        RequestId late = lastInstallmentRequest();
        assertThat(timeouts.timeOutBatch(TimeOutPaymentsUseCase.MAX_BATCH).handled()).isZero();
        clock.advance(TIMEOUT);
        assertThat(timeouts.timeOutBatch(TimeOutPaymentsUseCase.MAX_BATCH)).isEqualTo(
                new TimeOutPaymentsUseCase.Batch(1, 1));
        assertThat(answer(WalletAnswer.DEBITED, late).applied()).isEqualTo(AnswerOutcome.REFUND_REQUESTED);
        assertThat(events.of(RefundRequested.class)).singleElement()
                .satisfies(e -> assertThat(e.refundedRequestId()).isEqualTo(late));
        Loan after = loans.get(loan.id());
        assertThat(after.remaining()).isEqualTo(after.total());
        assertThat(after.consecutiveMisses()).isZero();
        // the refund's own credit answer is not one of our requests
        RequestId refund = events.of(RefundRequested.class).get(0).refundRequestId();
        assertThat(answer(WalletAnswer.CREDITED, refund).kind()).isEqualTo(Outcome.Kind.UNKNOWN_REQUEST);
    }

    @Test
    void unansweredDisbursementIsResentWithTheSameRequestId() {
        Loan loan = takeMinibank(100_000, 8);
        events.clear();
        clock.advance(TIMEOUT);
        assertThat(timeouts.timeOutBatch(TimeOutPaymentsUseCase.MAX_BATCH).handled()).isEqualTo(1);
        assertThat(events.of(DisbursementRequested.class)).singleElement()
                .satisfies(e -> assertThat(e.requestId()).isEqualTo(loan.disburseRequestId()));
    }

    // --- repayments, shorten, queries -----------------------------------------------------------------------------

    @Test
    void repaymentAndRepayAll() {
        Loan loan = disbursed(100_000, 8);
        RequestId partial = repay.repay(PLAYER, loan.id(), 10_000L);
        assertThat(events.of(RepaymentRequested.class)).singleElement()
                .satisfies(e -> assertThat(e.requestId()).isEqualTo(partial));
        assertThat(answer(WalletAnswer.DEBITED, partial).applied()).isEqualTo(AnswerOutcome.REPAYMENT_PAID);
        RequestId all = repay.repay(PLAYER, loan.id(), null);
        assertThat(answer(WalletAnswer.DEBIT_REJECTED, all).applied()).isEqualTo(AnswerOutcome.REPAYMENT_REJECTED);
        RequestId again = repay.repay(PLAYER, loan.id(), null);
        assertThat(answer(WalletAnswer.DEBITED, again).applied()).isEqualTo(AnswerOutcome.REPAID);
        assertThat(loans.get(loan.id()).status()).isEqualTo(LoanStatus.CLOSED);
    }

    @Test
    void foreignLoansAreNotFound() {
        Loan loan = disbursed(100_000, 8);
        assertThatThrownBy(() -> getLoans.loan(OTHER, loan.id())).isInstanceOf(LoanNotFoundException.class);
        assertThatThrownBy(() -> repay.repay(OTHER, loan.id(), null)).isInstanceOf(LoanNotFoundException.class);
        assertThatThrownBy(() -> shorten.shorten(OTHER, loan.id(), 1)).isInstanceOf(LoanNotFoundException.class);
        assertThatThrownBy(() -> extend.extend(OTHER, loan.id(), 1)).isInstanceOf(LoanNotFoundException.class);
        assertThatThrownBy(() -> extend.extend(PLAYER, LoanId.newId(), 1)).isInstanceOf(LoanNotFoundException.class);
        assertThat(getLoans.loans(OTHER)).isEmpty();
        assertThat(getLoans.loans(PLAYER)).extracting(Loan::id).containsExactly(loan.id());
    }

    @Test
    void shortenRecalculatesAndIsSaved() {
        Loan loan = disbursed(100_000, 8);
        Loan shortened = shorten.shorten(PLAYER, loan.id(), 4);
        assertThat(shortened.weeksLeft()).isEqualTo(4);
        assertThat(loans.get(loan.id()).weeklyPayment()).isEqualTo(shortened.weeklyPayment());
        assertThat(events.of(com.airlinemanager.banking.domain.event.LoanTermsChanged.class)).singleElement()
                .satisfies(e -> {
                    assertThat(e.weeklyPayment()).isEqualTo(shortened.weeklyPayment());
                    assertThat(e.reason()).isEqualTo(com.airlinemanager.banking.domain.model.LoanTermsChangeReason.SHORTEN);
                });
    }

    @Test
    void extendUsesTheBanksLongestTermAndPublishesLoanTermsChangedExtend() {
        Loan loan = disbursed(100_000, 8);
        Loan extended = extend.extend(PLAYER, loan.id(), 4);
        assertThat(extended.weeksLeft()).isEqualTo(12);
        assertThat(loans.get(loan.id()).remaining()).isEqualTo(extended.remaining());
        assertThat(loans.get(loan.id()).charges()).isEqualTo(extended.charges());
        assertThat(events.of(com.airlinemanager.banking.domain.event.LoanTermsChanged.class)).singleElement()
                .satisfies(e -> {
                    assertThat(e.reason()).isEqualTo(com.airlinemanager.banking.domain.model.LoanTermsChangeReason.EXTEND);
                    assertThat(e.weeklyPayment()).isEqualTo(extended.weeklyPayment());
                    assertThat(e.weeksLeft()).isEqualTo(12);
                });
        assertThatThrownBy(() -> extend.extend(PLAYER, loan.id(), 1))
                .isInstanceOf(com.airlinemanager.banking.domain.exception.InvalidTermException.class);
    }

    @Test
    void quoteHasNoSideEffects() {
        var q = quote.quote(MINIBANK.id(), 100_000, 8);
        assertThat(q.total()).isEqualTo(100_000 + q.charges());
        assertThat(loans.rows).isEmpty();
        assertThat(events.published).isEmpty();
        assertThat(loans.playerLocks).isEmpty();
    }

    @Test
    void banksShowLockStateLimitAndRates() {
        disbursed(500_000, 4);
        List<BankView> views = getBanks.banks(PLAYER);
        assertThat(views).extracting(v -> v.bank().id().code())
                .containsExactly("MINIBANK", "HARBOUR", "NORTHLINE", "SUMMIT", "ATLAS");
        BankView minibank = views.get(0);
        assertThat(minibank.unlocked()).isTrue();
        assertThat(minibank.availableToBorrow()).isEqualTo(2_000_000 - loans.findByPlayer(PLAYER).get(0).remaining());
        assertThat(minibank.last7DaysBp()).hasSize(7).last().isEqualTo(minibank.currentBp());
        assertThat(views.get(1).unlocked()).isFalse();
        assertThat(views.get(1).availableToBorrow()).isZero();
    }
}
