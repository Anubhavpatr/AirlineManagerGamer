package com.airlinemanager.staff.domain.model;

import com.airlinemanager.domaincore.AggregateRoot;
import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.domaincore.Preconditions;
import com.airlinemanager.staff.domain.event.HiringPaymentRequested;
import com.airlinemanager.staff.domain.event.StaffRefundRequested;
import com.airlinemanager.staff.domain.event.WorkforceChanged;
import com.airlinemanager.staff.domain.exception.HiringPendingException;
import com.airlinemanager.staff.domain.exception.InvalidWorkersException;
import com.airlinemanager.staff.domain.exception.NotEnoughAgencyWorkersException;
import com.airlinemanager.staff.domain.exception.NotEnoughIdleWorkersException;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * A player's staff (ADR 0035, round 10 brief, A).
 *
 * <p>{@code jobs} = the jobs of the player's assets (kept per asset kind); {@code permanent} = staff hired for
 * good. Derived (source): {@code agency = max(0, jobs − permanent)} (agency workers fill whatever permanent staff
 * do not; idle agency workers leave by themselves) and {@code idle = max(0, permanent − jobs)} (idle permanent
 * staff are still paid). {@code dailyPayroll = agency × agencyWage + permanent × permanentWage} with the wages it
 * was last computed with (the configured wages are applied at every change, decision D6). Every change of jobs,
 * permanent staff or the pay records {@link WorkforceChanged}.
 *
 * <p>Hiring (source: converting agency workers into permanent staff is a one-off payment) is a saga with the
 * wallet, like a loan payment: at most one {@code PAYMENT_PENDING} hiring per player; the hiring requests are
 * children of this aggregate (decision D1).
 */
public final class Workforce extends AggregateRoot<PlayerId> {

    public static final String INVALID = "staff.invalid_workforce";
    public static final String REQUEST_MISMATCH = "staff.request_mismatch";

    private final PlayerId playerId;
    private int hubJobs;
    private int routeJobs;
    private int aircraftJobs;
    private int permanent;
    private Wages wages;
    private long dailyPayroll;
    private final List<HiringRequest> hirings;

    private Workforce(PlayerId playerId, int hubJobs, int routeJobs, int aircraftJobs, int permanent, Wages wages,
                      long dailyPayroll, List<HiringRequest> hirings) {
        this.playerId = Preconditions.requireNonNull(playerId, INVALID, "playerId is required");
        Preconditions.require(hubJobs >= 0 && routeJobs >= 0 && aircraftJobs >= 0 && permanent >= 0, INVALID,
                "jobs and permanent staff are never negative");
        this.wages = Preconditions.requireNonNull(wages, INVALID, "wages are required");
        Preconditions.require(dailyPayroll >= 0, INVALID, "dailyPayroll must not be negative");
        this.hubJobs = hubJobs;
        this.routeJobs = routeJobs;
        this.aircraftJobs = aircraftJobs;
        this.permanent = permanent;
        this.dailyPayroll = dailyPayroll;
        this.hirings = new ArrayList<>(hirings == null ? List.of() : hirings);
        Preconditions.require(this.hirings.stream().filter(HiringRequest::isPending).count() <= 1, INVALID,
                "at most one hiring waits for the wallet");
    }

    /** An empty workforce (no asset yet), computed with {@code wages}. Records no event. */
    public static Workforce start(PlayerId playerId, Wages wages) {
        return new Workforce(playerId, 0, 0, 0, 0, wages, 0, List.of());
    }

    /** Rehydrates from persistence. Records no events. */
    public static Workforce restore(PlayerId playerId, int hubJobs, int routeJobs, int aircraftJobs, int permanent,
                                    Wages wages, long dailyPayroll, List<HiringRequest> hirings) {
        return new Workforce(playerId, hubJobs, routeJobs, aircraftJobs, permanent, wages, dailyPayroll, hirings);
    }

    // --- assets ----------------------------------------------------------------------------------------

    /** An asset of {@code kind} bringing {@code jobs} jobs was bought or delivered. */
    public void assetAdded(AssetKind kind, int jobs, Wages current, Instant now) {
        Preconditions.require(jobs >= 0, INVALID, "jobs must not be negative");
        Snapshot before = snapshot();
        addJobs(kind, jobs);
        recompute(before, current, now);
    }

    /** An asset of {@code kind} that brought {@code jobs} jobs was closed or sold. */
    public void assetRemoved(AssetKind kind, int jobs, Wages current, Instant now) {
        Preconditions.require(jobs >= 0, INVALID, "jobs must not be negative");
        Snapshot before = snapshot();
        addJobs(kind, -jobs);
        recompute(before, current, now);
    }

    private void addJobs(AssetKind kind, int delta) {
        Preconditions.requireNonNull(kind, INVALID, "kind is required");
        switch (kind) {
            case HUB -> hubJobs = Math.max(0, Math.addExact(hubJobs, delta));
            case ROUTE -> routeJobs = Math.max(0, Math.addExact(routeJobs, delta));
            case AIRCRAFT -> aircraftJobs = Math.max(0, Math.addExact(aircraftJobs, delta));
        }
    }

    // --- hiring ----------------------------------------------------------------------------------------

    /**
     * Converts {@code workers} agency workers into permanent staff, once the wallet has debited
     * {@code workers × hiringCost}: records the hiring and its debit.
     *
     * @throws InvalidWorkersException         {@code staff.invalid_workers}: missing or below 1
     * @throws HiringPendingException          {@code staff.hiring_pending}: a hiring waits for the wallet
     * @throws NotEnoughAgencyWorkersException {@code staff.not_enough_agency_workers}: more than the agency workers
     */
    public HiringRequest requestHiring(Integer workers, UUID requestId, Wages current, Instant now) {
        Preconditions.requireNonNull(current, INVALID, "wages are required");
        Preconditions.requireNonNull(now, INVALID, "now is required");
        int count = requireWorkers(workers);
        if (pendingHiring().isPresent()) {
            throw new HiringPendingException("A hiring of player " + playerId + " still waits for the wallet");
        }
        if (count > agency()) {
            throw new NotEnoughAgencyWorkersException("Player " + playerId + " has " + agency()
                    + " agency workers, not " + count);
        }
        HiringRequest hiring = HiringRequest.request(requestId, count, current.hiringCost(count), now);
        hirings.add(hiring);
        registerEvent(new HiringPaymentRequested(UUID.randomUUID(), now, playerId, requestId, count, hiring.cost()));
        return hiring;
    }

    /**
     * Applies the wallet's answer to one of this workforce's hiring requests. Idempotent: a repeat, a credit (the
     * answer to a refund) or an answer to a request already resolved changes nothing, except a debit that arrives
     * after the timeout, which is refunded once.
     *
     * @throws InvariantViolationException {@value #REQUEST_MISMATCH} if {@code requestId} is not one of these
     */
    public AnswerOutcome applyAnswer(WalletAnswer answer, UUID requestId, Wages current, Instant now) {
        Preconditions.requireNonNull(answer, INVALID, "answer is required");
        Preconditions.requireNonNull(now, INVALID, "now is required");
        HiringRequest hiring = hiring(requestId).orElseThrow(() -> new InvariantViolationException(REQUEST_MISMATCH,
                "Request " + requestId + " is not a hiring of player " + playerId));
        return switch (answer) {
            case DEBITED -> switch (hiring.status()) {
                case PAYMENT_PENDING -> hire(hiring, current, now);
                case TIMED_OUT -> hiring.refundRequestId().isPresent() ? AnswerOutcome.NO_CHANGE
                        : refund(hiring, hiring.cost(), now);
                case HIRED, REJECTED -> AnswerOutcome.NO_CHANGE;
            };
            case DEBIT_REJECTED -> {
                if (!hiring.isPending()) {
                    yield AnswerOutcome.NO_CHANGE;
                }
                hiring.end(HiringStatus.REJECTED, now);
                yield AnswerOutcome.HIRING_REJECTED;
            }
            case CREDITED -> AnswerOutcome.NO_CHANGE;
        };
    }

    /**
     * The debit was taken: the workers become permanent, capped at the agency workers there are now (the jobs may
     * have shrunk meanwhile, decision D3); the cost of the excess is refunded with {@code staff.refund}.
     */
    private AnswerOutcome hire(HiringRequest hiring, Wages current, Instant now) {
        Snapshot before = snapshot();
        int hired = Math.min(hiring.workers(), agency());
        int excess = hiring.workers() - hired;
        hiring.hire(hired, now);
        permanent = Math.addExact(permanent, hired);
        if (excess > 0) {
            refund(hiring, Math.multiplyExact(excess, hiring.costPerWorker()), now);
        }
        recompute(before, current, now);
        return AnswerOutcome.HIRED;
    }

    private AnswerOutcome refund(HiringRequest hiring, long amount, Instant now) {
        UUID refundId = StaffRequestIds.refund(hiring.requestId());
        hiring.refunded(refundId, amount);
        registerEvent(new StaffRefundRequested(UUID.randomUUID(), now, playerId, refundId, hiring.requestId(),
                amount));
        return AnswerOutcome.REFUND_REQUESTED;
    }

    /** A hiring waits for the wallet since {@code timeout} or longer (real time). */
    public boolean isHiringOverdue(Instant now, Duration timeout) {
        return pendingHiring().filter(h -> !h.requestedAt().plus(timeout).isAfter(now)).isPresent();
    }

    /**
     * The hiring got no answer within {@code timeout} (the job's domain re-check): {@code TIMED_OUT}, nothing
     * else changes; a debit that still arrives is refunded.
     *
     * @return {@code true} if a hiring timed out
     */
    public boolean timeOutHiring(Instant now, Duration timeout) {
        Preconditions.requireNonNull(now, INVALID, "now is required");
        Preconditions.requireNonNull(timeout, INVALID, "timeout is required");
        if (!isHiringOverdue(now, timeout)) {
            return false;
        }
        pendingHiring().orElseThrow().end(HiringStatus.TIMED_OUT, now);
        return true;
    }

    // --- retirement ------------------------------------------------------------------------------------

    /**
     * Retires {@code workers} idle permanent staff (source: retire idle staff to save wages; ours: free and
     * immediate).
     *
     * @throws InvalidWorkersException       {@code staff.invalid_workers}: missing or below 1
     * @throws NotEnoughIdleWorkersException {@code staff.not_enough_idle_workers}: more than the idle staff
     */
    public void retire(Integer workers, Wages current, Instant now) {
        Preconditions.requireNonNull(current, INVALID, "wages are required");
        Preconditions.requireNonNull(now, INVALID, "now is required");
        int count = requireWorkers(workers);
        if (count > idle()) {
            throw new NotEnoughIdleWorkersException("Player " + playerId + " has " + idle()
                    + " idle permanent workers, not " + count);
        }
        Snapshot before = snapshot();
        permanent -= count;
        recompute(before, current, now);
    }

    // --- helpers -----------------------------------------------------------------------------------------

    private static int requireWorkers(Integer workers) {
        if (workers == null || workers < 1) {
            throw new InvalidWorkersException("workers must be at least 1, not " + workers);
        }
        return workers;
    }

    /** What {@link WorkforceChanged} reports. */
    private record Snapshot(int jobs, int permanent, Wages wages) {
    }

    private Snapshot snapshot() {
        return new Snapshot(jobs(), permanent, wages);
    }

    private void recompute(Snapshot before, Wages current, Instant now) {
        Preconditions.requireNonNull(current, INVALID, "wages are required");
        Preconditions.requireNonNull(now, INVALID, "now is required");
        wages = current;
        dailyPayroll = current.dailyPayroll(agency(), permanent);
        if (before.jobs() != jobs() || before.permanent() != permanent || !before.wages().samePayAs(current)) {
            registerEvent(new WorkforceChanged(UUID.randomUUID(), now, playerId, jobs(), agency(), permanent, idle(),
                    dailyPayroll, now));
        }
    }

    public Optional<HiringRequest> hiring(UUID requestId) {
        return hirings.stream().filter(h -> h.requestId().equals(requestId)).findFirst();
    }

    public boolean ownsRequest(UUID requestId) {
        return hiring(requestId).isPresent();
    }

    public Optional<HiringRequest> pendingHiring() {
        return hirings.stream().filter(HiringRequest::isPending).findFirst();
    }

    public int jobs() {
        return hubJobs + routeJobs + aircraftJobs;
    }

    /** {@code max(0, jobs − permanent)}. */
    public int agency() {
        return Math.max(0, jobs() - permanent);
    }

    /** {@code max(0, permanent − jobs)}. */
    public int idle() {
        return Math.max(0, permanent - jobs());
    }

    @Override
    public PlayerId id() { return playerId; }
    public PlayerId playerId() { return playerId; }
    public int hubJobs() { return hubJobs; }
    public int routeJobs() { return routeJobs; }
    public int aircraftJobs() { return aircraftJobs; }
    public int permanent() { return permanent; }
    /** The wages {@link #dailyPayroll()} was computed with. */
    public Wages wages() { return wages; }
    public long dailyPayroll() { return dailyPayroll; }
    public List<HiringRequest> hirings() { return List.copyOf(hirings); }

    @Override
    public boolean equals(Object o) {
        return o instanceof Workforce other && playerId.equals(other.playerId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(playerId);
    }
}
