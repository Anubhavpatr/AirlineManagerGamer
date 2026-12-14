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
import com.airlinemanager.domaincore.AggregateRoot;
import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.domaincore.Preconditions;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * A bank loan (ADR 0027, brief section B): a choreographed saga with the wallet.
 *
 * <pre>
 * take ─► PENDING_DISBURSEMENT ──credited──► ACTIVE ──last payment──► CLOSED
 *                                              │
 *                                              └──3rd missed installment in a row──► DEFAULTED ──repaid──► CLOSED
 * </pre>
 *
 * <p>Money requests ({@code wallet.CreditRequested} / {@code DebitRequested}) are recorded as events and
 * leave through the outbox. A loan has at most <b>one</b> request in flight (the "pending" slot): the
 * disbursement, one installment attempt or one repayment. While it is in flight the installment job
 * skips the loan and the player's repayment or shorten request is refused with
 * {@code banking.payment_pending}; so every amount below is computed from a settled state.
 *
 * <p>Time: due dates ({@code scheduledDueAt}, {@code nextAttemptAt}, an installment's {@code dueAt}) are
 * <b>game</b> instants (a week = 10,080 game minutes); request and answer times are real instants.
 */
public final class Loan extends AggregateRoot<LoanId> {

    public static final String INVALID = "banking.invalid_loan";
    public static final String REQUEST_MISMATCH = "banking.request_mismatch";
    public static final String PAYMENT_TIMEOUT = "banking.payment_timeout";

    private final LoanId id;
    private final PlayerId playerId;
    private final BankId bankId;
    private final long principal;
    private final int annualRateBp;
    private long charges;
    private long total;
    private final int termWeeks;
    private final RequestId disburseRequestId;
    private final Instant requestedAt;
    private LoanStatus status;
    private long weeklyPayment;
    private long remaining;
    private int weeksLeft;
    private int consecutiveMisses;
    private int disbursementResends;
    private Instant disbursedAt;
    private Instant scheduledDueAt;
    private Instant nextAttemptAt;
    private Instant closedAt;
    private Instant defaultedAt;
    private RequestId pendingRequestId;
    private PaymentKind pendingKind;
    private Instant pendingSince;
    private final List<Installment> installments;
    private final List<Repayment> repayments;
    private LoanKind kind = LoanKind.EXPRESS;
    private MarketForecast forecast;

    private Loan(LoanId id, PlayerId playerId, BankId bankId, long principal, int annualRateBp, long charges, long total,
                 int termWeeks, RequestId disburseRequestId, Instant requestedAt, LoanStatus status, long weeklyPayment,
                 long remaining, int weeksLeft, int consecutiveMisses, int disbursementResends, Instant disbursedAt,
                 Instant scheduledDueAt, Instant nextAttemptAt, Instant closedAt, Instant defaultedAt,
                 RequestId pendingRequestId, PaymentKind pendingKind, Instant pendingSince,
                 List<Installment> installments, List<Repayment> repayments) {
        this.id = Preconditions.requireNonNull(id, INVALID, "id is required");
        this.playerId = Preconditions.requireNonNull(playerId, INVALID, "playerId is required");
        this.bankId = Preconditions.requireNonNull(bankId, INVALID, "bankId is required");
        Preconditions.require(principal > 0 && annualRateBp > 0 && charges >= 0 && termWeeks >= 1, INVALID,
                "principal, rate and term are positive");
        Preconditions.require(total == principal + charges, INVALID, "total = principal + charges");
        this.disburseRequestId = Preconditions.requireNonNull(disburseRequestId, INVALID, "disburseRequestId is required");
        this.requestedAt = Preconditions.requireNonNull(requestedAt, INVALID, "requestedAt is required");
        this.status = Preconditions.requireNonNull(status, INVALID, "status is required");
        Preconditions.require(remaining >= 0 && weeksLeft >= 0 && weeklyPayment >= 0 && consecutiveMisses >= 0
                && disbursementResends >= 0, INVALID, "amounts and counters are never negative");
        Preconditions.require((pendingRequestId == null) == (pendingKind == null)
                && (pendingKind == null) == (pendingSince == null), INVALID, "the pending slot is all or nothing");
        Preconditions.require((status == LoanStatus.PENDING_DISBURSEMENT) == (pendingKind == PaymentKind.DISBURSEMENT),
                INVALID, "exactly a loan being disbursed has a pending disbursement");
        Preconditions.require((status == LoanStatus.CLOSED) == (remaining == 0), INVALID,
                "exactly a closed loan owes nothing");
        Preconditions.require(status == LoanStatus.PENDING_DISBURSEMENT
                || (disbursedAt != null && scheduledDueAt != null && nextAttemptAt != null), INVALID,
                "a disbursed loan has its dates");
        this.principal = principal;
        this.annualRateBp = annualRateBp;
        this.charges = charges;
        this.total = total;
        this.termWeeks = termWeeks;
        this.weeklyPayment = weeklyPayment;
        this.remaining = remaining;
        this.weeksLeft = weeksLeft;
        this.consecutiveMisses = consecutiveMisses;
        this.disbursementResends = disbursementResends;
        this.disbursedAt = disbursedAt;
        this.scheduledDueAt = scheduledDueAt;
        this.nextAttemptAt = nextAttemptAt;
        this.closedAt = closedAt;
        this.defaultedAt = defaultedAt;
        this.pendingRequestId = pendingRequestId;
        this.pendingKind = pendingKind;
        this.pendingSince = pendingSince;
        this.installments = new ArrayList<>(installments == null ? List.of() : installments);
        this.repayments = new ArrayList<>(repayments == null ? List.of() : repayments);
    }

    // --- taking a loan -------------------------------------------------------------------------------

    /**
     * A new loan of {@code quote} at {@code bank}, checked against the player's {@code standing} (read under
     * the player's lock). Records the disbursement credit.
     *
     * @throws BankLockedException      {@code banking.bank_locked}
     * @throws DefaultedException       {@code banking.defaulted}
     * @throws AmountOverLimitException {@code banking.amount_over_limit}: outstanding + principal &gt; max
     */
    public static Loan take(LoanId id, PlayerId playerId, Bank bank, LoanQuote quote, BorrowerStanding standing,
                            Instant now) {
        Preconditions.requireNonNull(bank, INVALID, "bank is required");
        Preconditions.requireNonNull(quote, INVALID, "quote is required");
        Preconditions.requireNonNull(standing, INVALID, "standing is required");
        Preconditions.require(quote.bankId().equals(bank.id()), INVALID, "the quote is of this bank");
        if (!standing.bankUnlocked()) {
            throw new BankLockedException("Bank " + bank.id() + " needs research " + bank.unlockResearchId());
        }
        if (standing.hasDefaultedLoan()) {
            throw new DefaultedException("A defaulted loan must be repaid before a new loan");
        }
        if (Math.addExact(standing.outstandingAtBank(), quote.principal()) > bank.maxOutstanding()) {
            throw new AmountOverLimitException("At most " + bank.availableToBorrow(standing.outstandingAtBank())
                    + " can be borrowed from " + bank.id() + " now");
        }
        return create(id, playerId, bank, quote, now, LoanKind.EXPRESS);
    }

    /** A new loan in {@code PENDING_DISBURSEMENT} with its disbursement credit; the caller has checked the standing. */
    private static Loan create(LoanId id, PlayerId playerId, Bank bank, LoanQuote quote, Instant now, LoanKind kind) {
        Preconditions.require(quote.bankId().equals(bank.id()), INVALID, "the quote is of this bank");
        RequestId disburse = LoanRequestIds.disbursement(Preconditions.requireNonNull(id, INVALID, "id is required"));
        Loan loan = new Loan(id, playerId, bank.id(), quote.principal(), quote.annualRateBp(), quote.charges(),
                quote.total(), quote.termWeeks(), disburse, now, LoanStatus.PENDING_DISBURSEMENT, quote.weeklyPayment(),
                quote.total(), quote.termWeeks(), 0, 0, null, null, null, null, null, disburse,
                PaymentKind.DISBURSEMENT, now, List.of(), List.of());
        loan.kind = kind;
        loan.registerEvent(new DisbursementRequested(UUID.randomUUID(), now, id, playerId, disburse, quote.principal()));
        return loan;
    }

    /**
     * Round 12 (brief M-b, ADR 0042): a market loan of {@code quote} (priced with the rating) at {@code bank}, with
     * the player's {@code forecast} of the structural profit of {@code quote.forecastGameDay()}. Checked against the
     * bank standing (unlocked, no defaulted loan; <b>not</b> the bank's express maximum: separate capacity) and the
     * {@code market} standing, both read under the player's lock and the rating row's lock. Otherwise exactly an
     * express loan: same disbursement saga, installments, repayments, shorten and extend, same events.
     *
     * @throws com.airlinemanager.banking.domain.exception.InvalidForecastException         {@code banking.invalid_forecast}
     * @throws BankLockedException                                                           {@code banking.bank_locked}
     * @throws DefaultedException                                                            {@code banking.defaulted}
     * @throws com.airlinemanager.banking.domain.exception.ForecastPendingException          {@code banking.forecast_pending}
     * @throws com.airlinemanager.banking.domain.exception.NoResultsYetException             {@code banking.no_results_yet}
     * @throws com.airlinemanager.banking.domain.exception.MarketCapacityExceededException {@code banking.market_capacity_exceeded}
     */
    public static Loan takeMarket(LoanId id, PlayerId playerId, Bank bank, MarketQuote quote, BorrowerStanding standing,
                                  MarketStanding market, Long forecast, Instant now) {
        Preconditions.requireNonNull(quote, INVALID, "quote is required");
        Preconditions.requireNonNull(market, INVALID, "market standing is required");
        Preconditions.requireNonNull(bank, INVALID, "bank is required");
        Preconditions.requireNonNull(standing, INVALID, "standing is required");
        MarketForecast.requireValid(forecast);
        if (!standing.bankUnlocked()) {
            throw new BankLockedException("Bank " + bank.id() + " needs research " + bank.unlockResearchId());
        }
        if (standing.hasDefaultedLoan()) {
            throw new DefaultedException("A defaulted loan must be repaid before a new loan");
        }
        market.requireCanBorrow(quote.quote().principal());
        // Not checked against the bank's express maximum: market loans have their own capacity (brief M-a).
        Loan loan = create(id, playerId, bank, quote.quote(), now, LoanKind.MARKET);
        loan.forecast = MarketForecast.open(id, playerId, quote.forecastGameDay(), forecast);
        return loan;
    }

    /**
     * Rehydrates a loan of {@code kind} with its forecast (a market loan's, else {@code null}). Records no events.
     */
    public static Loan restore(Loan loan, LoanKind kind, MarketForecast forecast) {
        Preconditions.requireNonNull(kind, INVALID, "kind is required");
        Preconditions.require((kind == LoanKind.MARKET) == (forecast != null), INVALID,
                "exactly a market loan has a forecast");
        Preconditions.require(forecast == null || forecast.loanId().equals(loan.id), INVALID,
                "the forecast is of this loan");
        loan.kind = kind;
        loan.forecast = forecast;
        return loan;
    }

    /** Rehydrates an express loan from persistence. Records no events. */
    public static Loan restore(LoanId id, PlayerId playerId, BankId bankId, long principal, int annualRateBp,
                               long charges, long total, int termWeeks, RequestId disburseRequestId,
                               Instant requestedAt, LoanStatus status, long weeklyPayment, long remaining,
                               int weeksLeft, int consecutiveMisses, int disbursementResends, Instant disbursedAt,
                               Instant scheduledDueAt, Instant nextAttemptAt, Instant closedAt, Instant defaultedAt,
                               RequestId pendingRequestId, PaymentKind pendingKind, Instant pendingSince,
                               List<Installment> installments, List<Repayment> repayments) {
        return new Loan(id, playerId, bankId, principal, annualRateBp, charges, total, termWeeks, disburseRequestId,
                requestedAt, status, weeklyPayment, remaining, weeksLeft, consecutiveMisses, disbursementResends,
                disbursedAt, scheduledDueAt, nextAttemptAt, closedAt, defaultedAt, pendingRequestId, pendingKind,
                pendingSince, installments, repayments);
    }

    // --- wallet answers --------------------------------------------------------------------------------

    /**
     * Applies the wallet's answer to one of this loan's requests. Idempotent: a repeat, or an answer of the
     * wrong kind (a credit to a debit), changes nothing.
     *
     * @param gameNow game time now (the disbursement starts the weekly schedule; a miss retries a game day later)
     * @throws InvariantViolationException {@value #REQUEST_MISMATCH} if {@code requestId} is not this loan's
     */
    public AnswerOutcome applyAnswer(WalletAnswer answer, RequestId requestId, Instant gameNow, Instant now) {
        Preconditions.requireNonNull(answer, INVALID, "answer is required");
        Preconditions.requireNonNull(gameNow, INVALID, "gameNow is required");
        Preconditions.requireNonNull(now, INVALID, "now is required");
        if (disburseRequestId.equals(requestId)) {
            return answer == WalletAnswer.CREDITED ? confirmDisbursement(gameNow, now) : AnswerOutcome.NO_CHANGE;
        }
        Optional<Installment> installment = installments.stream()
                .filter(i -> i.requestId().equals(requestId)).findFirst();
        if (installment.isPresent()) {
            return switch (answer) {
                case DEBITED -> installmentDebited(installment.get(), now);
                case DEBIT_REJECTED -> installmentRejected(installment.get(), gameNow, now);
                case CREDITED -> AnswerOutcome.NO_CHANGE;
            };
        }
        Optional<Repayment> repayment = repayments.stream()
                .filter(r -> r.requestId().equals(requestId)).findFirst();
        if (repayment.isPresent()) {
            return switch (answer) {
                case DEBITED -> repaymentDebited(repayment.get(), now);
                case DEBIT_REJECTED -> repaymentRejected(repayment.get(), now);
                case CREDITED -> AnswerOutcome.NO_CHANGE;
            };
        }
        throw new InvariantViolationException(REQUEST_MISMATCH, "Request " + requestId + " is not one of loan " + id);
    }

    /** Whether {@code requestId} is a request of this loan (disbursement, installment or repayment). */
    public boolean ownsRequest(RequestId requestId) {
        return disburseRequestId.equals(requestId)
                || installments.stream().anyMatch(i -> i.requestId().equals(requestId))
                || repayments.stream().anyMatch(r -> r.requestId().equals(requestId));
    }

    private AnswerOutcome confirmDisbursement(Instant gameNow, Instant now) {
        if (status != LoanStatus.PENDING_DISBURSEMENT) {
            return AnswerOutcome.NO_CHANGE;
        }
        status = LoanStatus.ACTIVE;
        disbursedAt = now;
        scheduledDueAt = gameNow.plus(LoanRules.GAME_WEEK);
        nextAttemptAt = scheduledDueAt;
        clearPending();
        registerEvent(new LoanDisbursed(UUID.randomUUID(), now, id, playerId, bankId, principal, annualRateBp, charges,
                total, weeklyPayment, termWeeks));
        return AnswerOutcome.DISBURSED;
    }

    private AnswerOutcome installmentDebited(Installment installment, Instant now) {
        return switch (installment.status()) {
            case PENDING -> {
                installment.paid(now);
                clearPending();
                remaining -= installment.amount();
                weeksLeft = Math.max(0, weeksLeft - 1);
                consecutiveMisses = 0;
                registerEvent(new LoanInstallmentPaid(UUID.randomUUID(), now, id, playerId, installment.number(),
                        installment.amount(), remaining));
                if (remaining == 0) {
                    yield close(now);
                }
                if (weeksLeft == 0) {
                    weeksLeft = 1; // a penalty can outlive the term: what is left is due next week
                }
                scheduledDueAt = scheduledDueAt.plus(LoanRules.GAME_WEEK);
                nextAttemptAt = scheduledDueAt;
                yield AnswerOutcome.INSTALLMENT_PAID;
            }
            case TIMED_OUT -> refundOnce(installment.refundRequestId().isPresent(), installment.requestId(),
                    installment.amount(), installment::refunded, now);
            case PAID, MISSED -> AnswerOutcome.NO_CHANGE;
        };
    }

    private AnswerOutcome installmentRejected(Installment installment, Instant gameNow, Instant now) {
        if (installment.status() != InstallmentStatus.PENDING) {
            return AnswerOutcome.NO_CHANGE;
        }
        long penalty = LoanRules.missedPenalty(installment.amount());
        installment.missed(penalty, now);
        clearPending();
        remaining = Math.addExact(remaining, penalty);
        consecutiveMisses++;
        registerEvent(new LoanInstallmentMissed(UUID.randomUUID(), now, id, playerId, installment.number(),
                installment.amount(), penalty, consecutiveMisses));
        if (consecutiveMisses >= LoanRules.MAX_CONSECUTIVE_MISSES) {
            status = LoanStatus.DEFAULTED;
            defaultedAt = now;
            registerEvent(new LoanDefaulted(UUID.randomUUID(), now, id, playerId, remaining));
            return AnswerOutcome.DEFAULTED;
        }
        nextAttemptAt = gameNow.plus(LoanRules.GAME_DAY);
        return AnswerOutcome.INSTALLMENT_MISSED;
    }

    private AnswerOutcome repaymentDebited(Repayment repayment, Instant now) {
        return switch (repayment.status()) {
            case PENDING -> {
                repayment.paid(now);
                clearPending();
                remaining -= repayment.amount();
                if (remaining == 0) {
                    yield close(now);
                }
                if (status == LoanStatus.ACTIVE) {
                    changeWeeklyPayment(LoanRules.weeklyPayment(remaining, Math.max(1, weeksLeft)),
                            LoanTermsChangeReason.REPAYMENT, now);
                }
                yield AnswerOutcome.REPAYMENT_PAID;
            }
            case CANCELLED -> refundOnce(repayment.refundRequestId().isPresent(), repayment.requestId(),
                    repayment.amount(), repayment::refunded, now);
            case PAID, REJECTED -> AnswerOutcome.NO_CHANGE;
        };
    }

    private AnswerOutcome repaymentRejected(Repayment repayment, Instant now) {
        if (repayment.status() != RepaymentStatus.PENDING) {
            return AnswerOutcome.NO_CHANGE;
        }
        repayment.end(RepaymentStatus.REJECTED, "wallet.insufficient_funds", now);
        clearPending();
        return AnswerOutcome.REPAYMENT_REJECTED;
    }

    private AnswerOutcome refundOnce(boolean alreadyRefunded, RequestId refunded, long amount,
                                     java.util.function.Consumer<RequestId> record, Instant now) {
        if (alreadyRefunded) {
            return AnswerOutcome.NO_CHANGE;
        }
        RequestId refund = LoanRequestIds.refund(id, refunded);
        record.accept(refund);
        registerEvent(new RefundRequested(UUID.randomUUID(), now, id, playerId, refund, refunded, amount));
        return AnswerOutcome.REFUND_REQUESTED;
    }

    private AnswerOutcome close(Instant now) {
        status = LoanStatus.CLOSED;
        closedAt = now;
        weeklyPayment = 0;
        weeksLeft = 0;
        registerEvent(new LoanRepaid(UUID.randomUUID(), now, id, playerId));
        return AnswerOutcome.REPAID;
    }

    // --- installments (the job) ----------------------------------------------------------------------

    /** Due now: {@code ACTIVE}, nothing in flight, and the next attempt's game instant has come. */
    public boolean isInstallmentDue(Instant gameNow) {
        return status == LoanStatus.ACTIVE && pendingKind == null && !nextAttemptAt.isAfter(gameNow);
    }

    /**
     * Records the next installment attempt and its debit if one is due (the job's domain re-check). The
     * amount is the weekly payment, or the exact remainder for the last week (or if less is owed).
     *
     * @return {@code true} if an installment was requested
     */
    public boolean requestInstallment(Instant gameNow, Instant now) {
        if (!isInstallmentDue(gameNow)) {
            return false;
        }
        int number = installments.size() + 1;
        long amount = weeksLeft <= 1 ? remaining : Math.min(weeklyPayment, remaining);
        RequestId requestId = LoanRequestIds.installment(id, number);
        installments.add(Installment.request(number, requestId, amount, nextAttemptAt, now));
        setPending(requestId, PaymentKind.INSTALLMENT, now);
        registerEvent(new InstallmentRequested(UUID.randomUUID(), now, id, playerId, requestId, number, amount));
        return true;
    }

    // --- the player's requests ---------------------------------------------------------------------------

    /**
     * A repayment of {@code amount} ({@code null}: the exact remainder, "repay all"). Allowed on an
     * {@code ACTIVE} or {@code DEFAULTED} loan with nothing in flight.
     *
     * @return the debit's request id
     * @throws LoanNotActiveException  {@code banking.loan_not_active}
     * @throws PaymentPendingException {@code banking.payment_pending}
     * @throws InvalidAmountException  {@code banking.invalid_amount}: not within 1..remaining
     */
    public RequestId requestRepayment(Long amount, Instant now) {
        if (status != LoanStatus.ACTIVE && status != LoanStatus.DEFAULTED) {
            throw new LoanNotActiveException("Loan " + id + " is " + status);
        }
        requireNothingPending();
        long value = amount == null ? remaining : amount;
        if (value < 1 || value > remaining) {
            throw new InvalidAmountException("A repayment is 1 to " + remaining + ", not " + value);
        }
        int number = repayments.size() + 1;
        RequestId requestId = LoanRequestIds.repayment(id, number);
        repayments.add(Repayment.request(number, requestId, value, value == remaining, now));
        setPending(requestId, PaymentKind.REPAYMENT, now);
        registerEvent(new RepaymentRequested(UUID.randomUUID(), now, id, playerId, requestId, value));
        return requestId;
    }

    /**
     * Shortens the term by {@code weeks} (source: in one-week steps, the rate unchanged): weeks left drop,
     * the weekly payment is {@code ceil(remaining / weeksLeft)}. At least one week stays. Records
     * {@code LoanTermsChanged} ({@code SHORTEN}) when the payment changes.
     *
     * @throws LoanNotActiveException  {@code banking.loan_not_active}
     * @throws PaymentPendingException {@code banking.payment_pending}
     * @throws InvalidTermException    {@code banking.invalid_term}
     */
    public void shorten(int weeks, Instant now) {
        Preconditions.requireNonNull(now, INVALID, "now is required");
        if (status != LoanStatus.ACTIVE) {
            throw new LoanNotActiveException("Loan " + id + " is " + status);
        }
        requireNothingPending();
        if (weeks < 1 || weeksLeft - weeks < 1) {
            throw new InvalidTermException("Loan " + id + " has " + weeksLeft + " weeks left; it can be shortened by 1 to "
                    + Math.max(0, weeksLeft - 1) + " weeks, not " + weeks);
        }
        weeksLeft -= weeks;
        changeWeeklyPayment(LoanRules.weeklyPayment(remaining, weeksLeft), LoanTermsChangeReason.SHORTEN, now);
    }

    /**
     * Extends the term by {@code weeks} (round 10 brief, B2; source: one-week steps, the rate not lowered; ours: the
     * rate keeps running on the extra weeks): {@code extra = ceil(remaining × annualRateBp × weeks / (52 × 10,000))}
     * is added to {@code charges}, {@code total} and {@code remaining}; weeks left grow by {@code weeks}; the weekly
     * payment is {@code ceil(remaining / weeksLeft)}. Records {@code LoanTermsChanged} ({@code EXTEND}) every time
     * (remaining and weeks left always change; ADR 0036).
     *
     * @param longestTermWeeks the bank's longest term: weeks left may not exceed it
     * @throws LoanNotActiveException  {@code banking.loan_not_active}
     * @throws PaymentPendingException {@code banking.payment_pending}
     * @throws InvalidTermException    {@code banking.invalid_term}: weeks below 1 or beyond the longest term
     */
    public void extend(int weeks, int longestTermWeeks, Instant now) {
        Preconditions.requireNonNull(now, INVALID, "now is required");
        if (status != LoanStatus.ACTIVE) {
            throw new LoanNotActiveException("Loan " + id + " is " + status);
        }
        requireNothingPending();
        if (weeks < 1 || (long) weeksLeft + weeks > longestTermWeeks) {
            throw new InvalidTermException("Loan " + id + " has " + weeksLeft + " weeks left and the longest term is "
                    + longestTermWeeks + " weeks; it can be extended by 1 to "
                    + Math.max(0, longestTermWeeks - weeksLeft) + " weeks, not " + weeks);
        }
        long extra = LoanRules.extensionCharges(remaining, annualRateBp, weeks);
        charges = Math.addExact(charges, extra);
        total = Math.addExact(total, extra);
        remaining = Math.addExact(remaining, extra);
        weeksLeft += weeks;
        weeklyPayment = LoanRules.weeklyPayment(remaining, weeksLeft);
        registerEvent(new LoanTermsChanged(UUID.randomUUID(), now, id, playerId, weeklyPayment, weeksLeft, remaining,
                LoanTermsChangeReason.EXTEND, now));
    }

    /**
     * Sets the weekly payment of a disbursed loan and records {@code banking.LoanTermsChanged} when it really
     * changes (round 9 brief, B2: Operations charges one seventh of it per game day).
     */
    private void changeWeeklyPayment(long newPayment, LoanTermsChangeReason reason, Instant now) {
        if (newPayment == weeklyPayment) {
            return;
        }
        weeklyPayment = newPayment;
        registerEvent(new LoanTermsChanged(UUID.randomUUID(), now, id, playerId, weeklyPayment, weeksLeft, remaining,
                reason, now));
    }

    // --- payment timeout (the job) ---------------------------------------------------------------------

    public boolean isPaymentOverdue(Instant now, Duration timeout) {
        return pendingKind != null && !pendingSince.plus(timeout).isAfter(now)
                && (pendingKind != PaymentKind.DISBURSEMENT || disbursementResends < LoanRules.MAX_DISBURSEMENT_RESENDS);
    }

    /**
     * The request in flight got no answer within {@code timeout} (real time; the job's domain re-check):
     * a disbursement credit is sent again with the same request id (at most
     * {@link LoanRules#MAX_DISBURSEMENT_RESENDS} times: a credit is never refused and the wallet
     * de-duplicates by request id); an installment attempt times out (no penalty, next attempt a game day
     * later); a repayment is cancelled. A debit that still arrives later is refunded.
     */
    public TimeoutOutcome timeOutPayment(Instant now, Duration timeout, Instant gameNow) {
        if (!isPaymentOverdue(now, timeout)) {
            return TimeoutOutcome.NONE;
        }
        RequestId overdue = pendingRequestId;
        return switch (pendingKind) {
            case DISBURSEMENT -> {
                disbursementResends++;
                pendingSince = now;
                registerEvent(new DisbursementRequested(UUID.randomUUID(), now, id, playerId, disburseRequestId,
                        principal));
                yield TimeoutOutcome.DISBURSEMENT_RESENT;
            }
            case INSTALLMENT -> {
                installment(overdue).timedOut(now);
                clearPending();
                nextAttemptAt = gameNow.plus(LoanRules.GAME_DAY);
                yield TimeoutOutcome.INSTALLMENT_TIMED_OUT;
            }
            case REPAYMENT -> {
                repayment(overdue).end(RepaymentStatus.CANCELLED, PAYMENT_TIMEOUT, now);
                clearPending();
                yield TimeoutOutcome.REPAYMENT_CANCELLED;
            }
        };
    }

    // --- helpers -------------------------------------------------------------------------------------------

    private void requireNothingPending() {
        if (pendingKind != null) {
            throw new PaymentPendingException("Loan " + id + " waits for the wallet (" + pendingKind + ")");
        }
    }

    private void setPending(RequestId requestId, PaymentKind kind, Instant since) {
        pendingRequestId = requestId;
        pendingKind = kind;
        pendingSince = since;
    }

    private void clearPending() {
        pendingRequestId = null;
        pendingKind = null;
        pendingSince = null;
    }

    private Installment installment(RequestId requestId) {
        return installments.stream().filter(i -> i.requestId().equals(requestId)).findFirst()
                .orElseThrow(() -> new InvariantViolationException(INVALID, "No installment " + requestId));
    }

    private Repayment repayment(RequestId requestId) {
        return repayments.stream().filter(r -> r.requestId().equals(requestId)).findFirst()
                .orElseThrow(() -> new InvariantViolationException(INVALID, "No repayment " + requestId));
    }

    /** What the player owes the bank on this loan for the limit: the remainder unless closed. */
    public long outstanding() {
        return status == LoanStatus.CLOSED ? 0 : remaining;
    }

    public boolean isOwnedBy(PlayerId player) {
        return playerId.equals(player);
    }

    @Override
    public LoanId id() { return id; }
    public PlayerId playerId() { return playerId; }
    public BankId bankId() { return bankId; }
    public long principal() { return principal; }
    public int annualRateBp() { return annualRateBp; }
    public long charges() { return charges; }
    public long total() { return total; }
    public int termWeeks() { return termWeeks; }
    public RequestId disburseRequestId() { return disburseRequestId; }
    public Instant requestedAt() { return requestedAt; }
    public LoanStatus status() { return status; }
    public long weeklyPayment() { return weeklyPayment; }
    public long remaining() { return remaining; }
    public int weeksLeft() { return weeksLeft; }
    public int consecutiveMisses() { return consecutiveMisses; }
    public int disbursementResends() { return disbursementResends; }
    public Optional<Instant> disbursedAt() { return Optional.ofNullable(disbursedAt); }
    /** Game instant of the current week's due date. */
    public Optional<Instant> scheduledDueAt() { return Optional.ofNullable(scheduledDueAt); }
    /** Game instant the installment job charges next (a retry after a miss is a game day later). */
    public Optional<Instant> nextAttemptAt() { return Optional.ofNullable(nextAttemptAt); }
    public Optional<Instant> closedAt() { return Optional.ofNullable(closedAt); }
    public Optional<Instant> defaultedAt() { return Optional.ofNullable(defaultedAt); }
    public Optional<RequestId> pendingRequestId() { return Optional.ofNullable(pendingRequestId); }
    public Optional<PaymentKind> pendingKind() { return Optional.ofNullable(pendingKind); }
    public Optional<Instant> pendingSince() { return Optional.ofNullable(pendingSince); }
    public List<Installment> installments() { return List.copyOf(installments); }
    public List<Repayment> repayments() { return List.copyOf(repayments); }
    /** Round 12: {@code EXPRESS} unless taken as a market loan. */
    public LoanKind kind() { return kind; }
    /** Round 12: the forecast of a market loan (read-only here: the credit rating judges it). */
    public Optional<MarketForecast> forecast() { return Optional.ofNullable(forecast); }

    @Override
    public boolean equals(Object o) {
        return o instanceof Loan other && id.equals(other.id);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id);
    }
}
