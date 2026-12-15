package com.airlinemanager.staff.domain.model;

import com.airlinemanager.domaincore.AggregateRoot;
import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.domaincore.Preconditions;
import com.airlinemanager.staff.domain.event.HiringPaymentRequested;
import com.airlinemanager.staff.domain.event.StaffRefundRequested;
import com.airlinemanager.staff.domain.event.TrainingPaymentRequested;
import com.airlinemanager.staff.domain.event.TrainingPointsChanged;
import com.airlinemanager.staff.domain.event.WorkforceChanged;
import com.airlinemanager.staff.domain.exception.HiringPendingException;
import com.airlinemanager.staff.domain.exception.InvalidWorkersException;
import com.airlinemanager.staff.domain.exception.NotEnoughAgencyWorkersException;
import com.airlinemanager.staff.domain.exception.NotEnoughIdleWorkersException;
import com.airlinemanager.staff.domain.exception.NotEnoughTrainableWorkersException;
import com.airlinemanager.staff.domain.exception.TrainingPendingException;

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
 *
 * <p>Round 12 (brief T-a to T-e, ADR 0041): the permanent workers have a level ({@link StaffLevels}: recruits, entry
 * workers and professionals per area, managers); hiring produces recruits. Training is a second wallet saga: at most
 * one {@code PAYMENT_PENDING} training per player, the training requests children of this aggregate too (a pending
 * hiring and a pending training may coexist). The daily payroll follows T-e (levels and managers); whenever the
 * training points {@code T[c]} derived from the levels change, {@link TrainingPointsChanged} is recorded.
 */
public final class Workforce extends AggregateRoot<PlayerId> {

    public static final String INVALID = "staff.invalid_workforce";
    public static final String REQUEST_MISMATCH = "staff.request_mismatch";

    private final PlayerId playerId;
    private int hubJobs;
    private int routeJobs;
    private int aircraftJobs;
    private StaffLevels levels;
    private Wages wages;
    private long dailyPayroll;
    private final List<HiringRequest> hirings;
    private final List<TrainingRequest> trainings;

    @SuppressWarnings("java:S107")
    private Workforce(PlayerId playerId, int hubJobs, int routeJobs, int aircraftJobs, StaffLevels levels, Wages wages,
                      long dailyPayroll, List<HiringRequest> hirings, List<TrainingRequest> trainings) {
        this.playerId = Preconditions.requireNonNull(playerId, INVALID, "playerId is required");
        Preconditions.require(hubJobs >= 0 && routeJobs >= 0 && aircraftJobs >= 0, INVALID,
                "jobs are never negative");
        this.levels = Preconditions.requireNonNull(levels, INVALID, "levels are required");
        this.wages = Preconditions.requireNonNull(wages, INVALID, "wages are required");
        Preconditions.require(dailyPayroll >= 0, INVALID, "dailyPayroll must not be negative");
        this.hubJobs = hubJobs;
        this.routeJobs = routeJobs;
        this.aircraftJobs = aircraftJobs;
        this.dailyPayroll = dailyPayroll;
        this.hirings = new ArrayList<>(hirings == null ? List.of() : hirings);
        this.trainings = new ArrayList<>(trainings == null ? List.of() : trainings);
        Preconditions.require(this.hirings.stream().filter(HiringRequest::isPending).count() <= 1, INVALID,
                "at most one hiring waits for the wallet");
        Preconditions.require(this.trainings.stream().filter(TrainingRequest::isPending).count() <= 1, INVALID,
                "at most one training waits for the wallet");
    }

    /** An empty workforce (no asset yet), computed with {@code wages}. Records no event. */
    public static Workforce start(PlayerId playerId, Wages wages) {
        return new Workforce(playerId, 0, 0, 0, StaffLevels.none(), wages, 0, List.of(), List.of());
    }

    /** Rehydrates a round 10 workforce (every permanent worker a recruit, no training). Records no events. */
    public static Workforce restore(PlayerId playerId, int hubJobs, int routeJobs, int aircraftJobs, int permanent,
                                    Wages wages, long dailyPayroll, List<HiringRequest> hirings) {
        return restore(playerId, hubJobs, routeJobs, aircraftJobs, StaffLevels.recruitsOnly(permanent), wages,
                dailyPayroll, hirings, List.of());
    }

    /** Rehydrates from persistence. Records no events. */
    @SuppressWarnings("java:S107")
    public static Workforce restore(PlayerId playerId, int hubJobs, int routeJobs, int aircraftJobs, StaffLevels levels,
                                    Wages wages, long dailyPayroll, List<HiringRequest> hirings,
                                    List<TrainingRequest> trainings) {
        return new Workforce(playerId, hubJobs, routeJobs, aircraftJobs, levels, wages, dailyPayroll, hirings,
                trainings);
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
        Optional<TrainingRequest> training = training(requestId);
        if (training.isPresent()) {
            return applyTrainingAnswer(answer, training.get(), current, now);
        }
        HiringRequest hiring = hiring(requestId).orElseThrow(() -> new InvariantViolationException(REQUEST_MISMATCH,
                "Request " + requestId + " is not a hiring or training of player " + playerId));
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
        levels = levels.hire(hired);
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

    // --- training (round 12, T-c) -----------------------------------------------------------------------

    /**
     * Moves {@code workers} workers of {@code area} up by {@code step}, once the wallet has debited
     * {@code workers × cost(step)}: records the training and its debit. Checked in this order: area, step, workers,
     * a pending training, the eligible workers.
     *
     * @throws com.airlinemanager.staff.domain.exception.InvalidAreaException         {@code staff.invalid_area}
     * @throws com.airlinemanager.staff.domain.exception.InvalidTrainingStepException {@code staff.invalid_training_step}
     * @throws InvalidWorkersException            {@code staff.invalid_workers}: missing, below 1 or above 1,000
     * @throws TrainingPendingException           {@code staff.training_pending}: a training waits for the wallet
     * @throws NotEnoughTrainableWorkersException {@code staff.not_enough_trainable_workers}: more than are eligible
     */
    public TrainingRequest requestTraining(String area, String step, Integer workers, UUID requestId,
                                           TrainingCosts costs, Instant now) {
        Preconditions.requireNonNull(costs, INVALID, "costs are required");
        Preconditions.requireNonNull(now, INVALID, "now is required");
        TrainingArea trainingArea = TrainingArea.parse(area);
        TrainingStep trainingStep = TrainingStep.parse(step);
        int count = requireWorkers(workers);
        if (count > TrainingRequest.MAX_WORKERS) {
            throw new InvalidWorkersException("workers must be at most " + TrainingRequest.MAX_WORKERS + ", not "
                    + count);
        }
        if (pendingTraining().isPresent()) {
            throw new TrainingPendingException("A training of player " + playerId + " still waits for the wallet");
        }
        int eligible = levels.eligible(trainingStep, trainingArea);
        if (count > eligible) {
            throw new NotEnoughTrainableWorkersException("Player " + playerId + " has " + eligible
                    + " workers who can take " + trainingStep + " in " + trainingArea + ", not " + count);
        }
        TrainingRequest training = TrainingRequest.request(requestId, trainingArea, trainingStep, count,
                costs.cost(trainingStep, count), now);
        trainings.add(training);
        registerEvent(new TrainingPaymentRequested(UUID.randomUUID(), now, playerId, requestId, trainingArea,
                trainingStep, count, training.cost()));
        return training;
    }

    private AnswerOutcome applyTrainingAnswer(WalletAnswer answer, TrainingRequest training, Wages current,
                                              Instant now) {
        return switch (answer) {
            case DEBITED -> switch (training.status()) {
                case PAYMENT_PENDING -> train(training, current, now);
                case TIMED_OUT -> training.refundRequestId().isPresent() ? AnswerOutcome.NO_CHANGE
                        : refundTraining(training, training.cost(), now);
                case TRAINED, REJECTED -> AnswerOutcome.NO_CHANGE;
            };
            case DEBIT_REJECTED -> {
                if (!training.isPending()) {
                    yield AnswerOutcome.NO_CHANGE;
                }
                training.end(TrainingStatus.REJECTED, now);
                yield AnswerOutcome.TRAINING_REJECTED;
            }
            case CREDITED -> AnswerOutcome.NO_CHANGE;
        };
    }

    /**
     * The debit was taken: the workers move up at once (ours: no duration), capped at the workers still eligible now
     * (they may have been retired or trained meanwhile); the cost of the excess is refunded with {@code staff.refund}.
     */
    private AnswerOutcome train(TrainingRequest training, Wages current, Instant now) {
        Snapshot before = snapshot();
        int trained = Math.min(training.workers(), levels.eligible(training.step(), training.area()));
        int excess = training.workers() - trained;
        training.train(trained, now);
        levels = levels.train(training.step(), training.area(), trained);
        if (excess > 0) {
            refundTraining(training, Math.multiplyExact(excess, training.costPerWorker()), now);
        }
        recompute(before, current, now);
        return AnswerOutcome.TRAINED;
    }

    private AnswerOutcome refundTraining(TrainingRequest training, long amount, Instant now) {
        UUID refundId = StaffRequestIds.refund(training.requestId());
        training.refunded(refundId, amount);
        registerEvent(new StaffRefundRequested(UUID.randomUUID(), now, playerId, refundId, training.requestId(),
                amount));
        return AnswerOutcome.REFUND_REQUESTED;
    }

    /** A training waits for the wallet since {@code timeout} or longer (real time). */
    public boolean isTrainingOverdue(Instant now, Duration timeout) {
        return pendingTraining().filter(t -> !t.requestedAt().plus(timeout).isAfter(now)).isPresent();
    }

    /**
     * The training got no answer within {@code timeout} (the job's domain re-check): {@code TIMED_OUT}, nothing
     * else changes; a debit that still arrives is refunded.
     *
     * @return {@code true} if a training timed out
     */
    public boolean timeOutTraining(Instant now, Duration timeout) {
        Preconditions.requireNonNull(now, INVALID, "now is required");
        Preconditions.requireNonNull(timeout, INVALID, "timeout is required");
        if (!isTrainingOverdue(now, timeout)) {
            return false;
        }
        pendingTraining().orElseThrow().end(TrainingStatus.TIMED_OUT, now);
        return true;
    }

    // --- retirement ------------------------------------------------------------------------------------

    /**
     * Retires {@code workers} idle permanent staff (source: retire idle staff to save wages; ours: free and
     * immediate). Round 12 (T-a, ours): recruits first, then entry workers, then professionals (each in area order),
     * managers last; retiring trained staff lowers the training points.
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
        levels = levels.retire(count);
        recompute(before, current, now);
    }

    // --- research perks (round 13, U-e) -----------------------------------------------------------------

    /**
     * The player's terms changed (a research perk raised the manager cover): recomputes the daily payroll and records
     * {@link WorkforceChanged} only when it changed. Pending hirings and trainings keep the cost they were asked for.
     */
    public void termsChanged(Wages current, Instant now) {
        recompute(snapshot(), current, now);
    }

    // --- helpers -----------------------------------------------------------------------------------------

    private static int requireWorkers(Integer workers) {
        if (workers == null || workers < 1) {
            throw new InvalidWorkersException("workers must be at least 1, not " + workers);
        }
        return workers;
    }

    /** What {@link WorkforceChanged} and {@link TrainingPointsChanged} report. */
    private record Snapshot(int jobs, int permanent, Wages wages, long dailyPayroll, TrainingPoints points) {
    }

    private Snapshot snapshot() {
        return new Snapshot(jobs(), permanent(), wages, dailyPayroll, trainingPoints());
    }

    private void recompute(Snapshot before, Wages current, Instant now) {
        Preconditions.requireNonNull(current, INVALID, "wages are required");
        Preconditions.requireNonNull(now, INVALID, "now is required");
        wages = current;
        dailyPayroll = current.dailyPayroll(agency(), levels);
        if (before.jobs() != jobs() || before.permanent() != permanent() || !before.wages().samePayAs(current)
                || before.dailyPayroll() != dailyPayroll) {
            registerEvent(new WorkforceChanged(UUID.randomUUID(), now, playerId, jobs(), agency(), permanent(), idle(),
                    dailyPayroll, now));
        }
        TrainingPoints points = trainingPoints();
        if (!points.equals(before.points())) {
            registerEvent(new TrainingPointsChanged(UUID.randomUUID(), now, playerId, points, now));
        }
    }

    public Optional<HiringRequest> hiring(UUID requestId) {
        return hirings.stream().filter(h -> h.requestId().equals(requestId)).findFirst();
    }

    public boolean ownsRequest(UUID requestId) {
        return hiring(requestId).isPresent() || training(requestId).isPresent();
    }

    public Optional<TrainingRequest> training(UUID requestId) {
        return trainings.stream().filter(t -> t.requestId().equals(requestId)).findFirst();
    }

    public Optional<TrainingRequest> pendingTraining() {
        return trainings.stream().filter(TrainingRequest::isPending).findFirst();
    }

    /** {@code T[c]} derived from the current levels (T-d). */
    public TrainingPoints trainingPoints() {
        return TrainingGauges.points(levels);
    }

    public Optional<HiringRequest> pendingHiring() {
        return hirings.stream().filter(HiringRequest::isPending).findFirst();
    }

    public int jobs() {
        return hubJobs + routeJobs + aircraftJobs;
    }

    /** {@code max(0, jobs − permanent)}. */
    public int agency() {
        return Math.max(0, jobs() - permanent());
    }

    /** {@code max(0, permanent − jobs)}. */
    public int idle() {
        return Math.max(0, permanent() - jobs());
    }

    @Override
    public PlayerId id() { return playerId; }
    public PlayerId playerId() { return playerId; }
    public int hubJobs() { return hubJobs; }
    public int routeJobs() { return routeJobs; }
    public int aircraftJobs() { return aircraftJobs; }
    /** All permanent workers, whatever the level. */
    public int permanent() { return levels.permanent(); }
    public StaffLevels levels() { return levels; }
    /** The wages {@link #dailyPayroll()} was computed with. */
    public Wages wages() { return wages; }
    public long dailyPayroll() { return dailyPayroll; }
    public List<HiringRequest> hirings() { return List.copyOf(hirings); }
    public List<TrainingRequest> trainings() { return List.copyOf(trainings); }

    @Override
    public boolean equals(Object o) {
        return o instanceof Workforce other && playerId.equals(other.playerId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(playerId);
    }
}
