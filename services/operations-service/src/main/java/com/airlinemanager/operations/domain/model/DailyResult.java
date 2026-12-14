package com.airlinemanager.operations.domain.model;

import com.airlinemanager.domaincore.AggregateRoot;
import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.domaincore.Preconditions;
import com.airlinemanager.operations.domain.event.DailyResultSettled;
import com.airlinemanager.operations.domain.event.DailyResultUnpaid;
import com.airlinemanager.operations.domain.event.DayCreditRequested;
import com.airlinemanager.operations.domain.event.DayDebitRequested;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * The result of one player's game day (ADR 0017), id {@code (playerId, gameDay)}: one line per route
 * flown, revenue, costs, profit and the loss carried in from earlier unpaid days.
 *
 * <p>Net amount {@code n = profit − carriedLoss}. {@code n > 0}: {@code wallet.CreditRequested}
 * ({@code flight.revenue}); {@code n < 0}: {@code wallet.DebitRequested} ({@code flight.loss}) of
 * {@code −n}; {@code n = 0}: settled at once. The request id is deterministic
 * ({@link SettlementRequestIds}). A refused debit makes the day {@code UNPAID}; its amount is carried
 * by the caller into the next settled day. Wallet answers are guarded by request id and are idempotent.
 *
 * <p>Round 9 (brief B1): {@code loanCharges} = one seventh of the player's weekly loan payments, read at
 * settlement and stored (a recomputation reads the stored value); accounting only, the wallet still moves the
 * net amount above. {@code structuralProfit = revenue − costs − loanCharges}.
 *
 * <p>Round 10 (brief B1): {@code payroll} = the player's daily payroll replicated from staff, read at settlement
 * and stored; accounting only (staff's own job pays it). {@code structuralProfit = revenue − costs − loanCharges −
 * payroll}.
 */
public final class DailyResult extends AggregateRoot<DailyResult.Id> {

    public static final String INVALID = "operations.invalid_daily_result";
    public static final String REQUEST_MISMATCH = "operations.request_mismatch";

    /** The aggregate's identity. */
    public record Id(PlayerId playerId, LocalDate gameDay) {
        public Id {
            Preconditions.requireNonNull(playerId, INVALID, "playerId is required");
            Preconditions.requireNonNull(gameDay, INVALID, "gameDay is required");
        }
    }

    private final Id id;
    private final List<RouteDayLine> lines;
    private final long revenue;
    private final long costs;
    private final long carriedLoss;
    private final long loanCharges;
    private final long payroll;
    private final RequestId requestId;
    private final Instant computedAt;
    private ResultStatus status;
    private Instant resolvedAt;

    private DailyResult(Id id, List<RouteDayLine> lines, long carriedLoss, long loanCharges, long payroll,
                        RequestId requestId, ResultStatus status, Instant computedAt, Instant resolvedAt) {
        this.id = Preconditions.requireNonNull(id, INVALID, "id is required");
        this.lines = List.copyOf(Preconditions.requireNonNull(lines, INVALID, "lines are required"));
        Preconditions.require(this.lines.stream().map(RouteDayLine::routeId).distinct().count() == this.lines.size(),
                INVALID, "One line per route");
        Preconditions.require(carriedLoss >= 0, INVALID, "carriedLoss must not be negative");
        this.revenue = this.lines.stream().mapToLong(RouteDayLine::revenue).sum();
        this.costs = this.lines.stream().mapToLong(RouteDayLine::costs).sum();
        this.carriedLoss = carriedLoss;
        Preconditions.require(loanCharges >= 0, INVALID, "loanCharges must not be negative");
        this.loanCharges = loanCharges;
        Preconditions.require(payroll >= 0, INVALID, "payroll must not be negative");
        this.payroll = payroll;
        this.requestId = Preconditions.requireNonNull(requestId, INVALID, "requestId is required");
        Preconditions.require(requestId.equals(SettlementRequestIds.of(id.playerId(), id.gameDay())), INVALID,
                "The request id is derived from player and game day");
        this.status = Preconditions.requireNonNull(status, INVALID, "status is required");
        this.computedAt = Preconditions.requireNonNull(computedAt, INVALID, "computedAt is required");
        Preconditions.require((status == ResultStatus.PENDING_PAYMENT) == (resolvedAt == null), INVALID,
                "Exactly the pending results are unresolved");
        Preconditions.require(status != ResultStatus.UNPAID || netAmount() < 0, INVALID, "Only a loss can be unpaid");
        this.resolvedAt = resolvedAt;
    }

    /**
     * Records the day's result with the loss carried in, and asks the wallet for the net amount
     * (or settles at once when it is zero).
     */
    public static DailyResult settle(PlayerId playerId, LocalDate gameDay, List<RouteDayLine> lines, long carriedLoss,
                                     Instant now) {
        return settle(playerId, gameDay, lines, carriedLoss, 0, now);
    }

    /** As {@link #settle(PlayerId, LocalDate, List, long, Instant)}, with the day's loan charges (round 9, B1). */
    public static DailyResult settle(PlayerId playerId, LocalDate gameDay, List<RouteDayLine> lines, long carriedLoss,
                                     long loanCharges, Instant now) {
        return settle(playerId, gameDay, lines, carriedLoss, loanCharges, 0, now);
    }

    /** As above, with the day's loan charges and payroll (round 10, B1). */
    public static DailyResult settle(PlayerId playerId, LocalDate gameDay, List<RouteDayLine> lines, long carriedLoss,
                                     long loanCharges, long payroll, Instant now) {
        Id id = new Id(playerId, gameDay);
        RequestId requestId = SettlementRequestIds.of(playerId, gameDay);
        DailyResult result = new DailyResult(id, lines, carriedLoss, loanCharges, payroll, requestId,
                ResultStatus.PENDING_PAYMENT, now, null);
        long net = result.netAmount();
        if (net > 0) {
            result.registerEvent(new DayCreditRequested(UUID.randomUUID(), now, playerId, requestId, net));
        } else if (net < 0) {
            result.registerEvent(new DayDebitRequested(UUID.randomUUID(), now, playerId, requestId, -net));
        } else {
            result.status = ResultStatus.SETTLED;
            result.resolvedAt = now;
            result.registerSettled(now);
        }
        return result;
    }

    /** Rehydrates from persistence. Records no events. */
    public static DailyResult restore(PlayerId playerId, LocalDate gameDay, List<RouteDayLine> lines, long carriedLoss,
                                      ResultStatus status, Instant computedAt, Instant resolvedAt) {
        return restore(playerId, gameDay, lines, carriedLoss, 0, status, computedAt, resolvedAt);
    }

    /** Rehydrates from persistence with the stored loan charges. Records no events. */
    public static DailyResult restore(PlayerId playerId, LocalDate gameDay, List<RouteDayLine> lines, long carriedLoss,
                                      long loanCharges, ResultStatus status, Instant computedAt, Instant resolvedAt) {
        return restore(playerId, gameDay, lines, carriedLoss, loanCharges, 0, status, computedAt, resolvedAt);
    }

    /** Rehydrates from persistence with the stored loan charges and payroll. Records no events. */
    public static DailyResult restore(PlayerId playerId, LocalDate gameDay, List<RouteDayLine> lines, long carriedLoss,
                                      long loanCharges, long payroll, ResultStatus status, Instant computedAt,
                                      Instant resolvedAt) {
        return new DailyResult(new Id(playerId, gameDay), lines, carriedLoss, loanCharges, payroll,
                SettlementRequestIds.of(playerId, gameDay), status, computedAt, resolvedAt);
    }

    /** The wallet credited the day's revenue. A debit day, a repeat or a late answer changes nothing. */
    public PaymentOutcome confirmCredit(RequestId answered, Instant now) {
        requireOwnRequest(answered);
        if (status != ResultStatus.PENDING_PAYMENT || netAmount() <= 0) {
            return PaymentOutcome.NO_CHANGE;
        }
        status = ResultStatus.SETTLED;
        resolvedAt = now;
        registerSettled(now);
        return PaymentOutcome.SETTLED;
    }

    /** The wallet collected the day's loss. A credit day, a repeat or a late answer changes nothing. */
    public PaymentOutcome confirmDebit(RequestId answered, Instant now) {
        requireOwnRequest(answered);
        if (status != ResultStatus.PENDING_PAYMENT || netAmount() >= 0) {
            return PaymentOutcome.NO_CHANGE;
        }
        status = ResultStatus.SETTLED;
        resolvedAt = now;
        registerSettled(now);
        return PaymentOutcome.SETTLED;
    }

    /**
     * The wallet refused the loss: {@code UNPAID}, {@link DailyResultUnpaid} recorded. The caller carries
     * {@link #unpaidAmount()} into the next settled day.
     */
    public PaymentOutcome rejectDebit(RequestId answered, String reason, Instant now) {
        requireOwnRequest(answered);
        Preconditions.requireNonBlank(reason, INVALID, "A rejection reason is required");
        if (status != ResultStatus.PENDING_PAYMENT || netAmount() >= 0) {
            return PaymentOutcome.NO_CHANGE;
        }
        status = ResultStatus.UNPAID;
        resolvedAt = now;
        registerEvent(new DailyResultUnpaid(UUID.randomUUID(), now, id.playerId(), id.gameDay(), -netAmount(), reason,
                profit(), revenue, costs, loanCharges, structuralProfit(), payroll));
        return PaymentOutcome.REJECTED;
    }

    private void registerSettled(Instant now) {
        registerEvent(new DailyResultSettled(UUID.randomUUID(), now, id.playerId(), id.gameDay(), revenue, costs,
                profit(), passengers(), lines.size(), loanCharges, structuralProfit(), payroll));
    }

    private void requireOwnRequest(RequestId answered) {
        if (!Objects.equals(requestId, answered)) {
            throw new InvariantViolationException(REQUEST_MISMATCH,
                    "Request " + answered + " is not the request of day " + id.gameDay() + " of " + id.playerId());
        }
    }

    /** {@code profit − carriedLoss}. */
    public long netAmount() {
        return profit() - carriedLoss;
    }

    /** The loss the wallet refused (0 unless {@code UNPAID}). */
    public long unpaidAmount() {
        return status == ResultStatus.UNPAID ? -netAmount() : 0;
    }

    public long profit() {
        return revenue - costs;
    }

    /**
     * {@code revenue − costs − loanCharges − payroll} (round 9, B1; payroll since round 10, B1): the number stars and
     * the ranking follow.
     */
    public long structuralProfit() {
        return profit() - loanCharges - payroll;
    }

    public long passengers() {
        return lines.stream().mapToLong(RouteDayLine::passengers).sum();
    }

    @Override
    public Id id() { return id; }
    public PlayerId playerId() { return id.playerId(); }
    public LocalDate gameDay() { return id.gameDay(); }
    public List<RouteDayLine> lines() { return lines; }
    public long revenue() { return revenue; }
    public long costs() { return costs; }
    public long carriedLoss() { return carriedLoss; }
    public long loanCharges() { return loanCharges; }
    public long payroll() { return payroll; }
    public RequestId requestId() { return requestId; }
    public ResultStatus status() { return status; }
    public Instant computedAt() { return computedAt; }
    public Optional<Instant> resolvedAt() { return Optional.ofNullable(resolvedAt); }
}
