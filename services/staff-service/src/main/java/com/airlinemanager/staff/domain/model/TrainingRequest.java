package com.airlinemanager.staff.domain.model;

import com.airlinemanager.domaincore.Preconditions;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * One training of a {@link Workforce} (a child entity like {@link HiringRequest}; round 12 brief T-c, decision D4):
 * {@code workers} workers of {@code area} moved up by {@code step} for {@code cost} (paid once). {@code trained}: how
 * many actually moved ({@code TRAINED} only; fewer than {@code workers} when fewer were eligible at payment, the rest
 * refunded). {@code refundRequestId} and {@code refunded}: the {@code staff.refund} credit, at most one per request.
 */
public final class TrainingRequest {

    public static final String INVALID = "staff.invalid_training";
    /** At most this many workers per training (T-c). */
    public static final int MAX_WORKERS = 1_000;

    private final UUID requestId;
    private final TrainingArea area;
    private final TrainingStep step;
    private final int workers;
    private final long cost;
    private final Instant requestedAt;
    private TrainingStatus status;
    private Instant resolvedAt;
    private int trained;
    private UUID refundRequestId;
    private long refunded;

    @SuppressWarnings("java:S107")
    private TrainingRequest(UUID requestId, TrainingArea area, TrainingStep step, int workers, long cost,
                            Instant requestedAt, TrainingStatus status, Instant resolvedAt, int trained,
                            UUID refundRequestId, long refunded) {
        this.requestId = Preconditions.requireNonNull(requestId, INVALID, "requestId is required");
        this.area = Preconditions.requireNonNull(area, INVALID, "area is required");
        this.step = Preconditions.requireNonNull(step, INVALID, "step is required");
        Preconditions.require(workers >= 1 && workers <= MAX_WORKERS && cost > 0, INVALID,
                "workers 1.." + MAX_WORKERS + " and a positive cost");
        this.requestedAt = Preconditions.requireNonNull(requestedAt, INVALID, "requestedAt is required");
        this.status = Preconditions.requireNonNull(status, INVALID, "status is required");
        Preconditions.require((status == TrainingStatus.PAYMENT_PENDING) == (resolvedAt == null), INVALID,
                "exactly a pending training is unresolved");
        Preconditions.require(trained >= 0 && trained <= workers && (status == TrainingStatus.TRAINED || trained == 0),
                INVALID, "only a trained request trained anyone, at most its workers");
        Preconditions.require((refundRequestId == null) == (refunded == 0) && refunded >= 0 && refunded <= cost,
                INVALID, "a refund has an id and an amount within the cost");
        this.workers = workers;
        this.cost = cost;
        this.resolvedAt = resolvedAt;
        this.trained = trained;
        this.refundRequestId = refundRequestId;
        this.refunded = refunded;
    }

    static TrainingRequest request(UUID requestId, TrainingArea area, TrainingStep step, int workers, long cost,
                                   Instant now) {
        return new TrainingRequest(requestId, area, step, workers, cost, now, TrainingStatus.PAYMENT_PENDING, null, 0,
                null, 0);
    }

    /** Rehydrates from persistence. */
    @SuppressWarnings("java:S107")
    public static TrainingRequest restore(UUID requestId, TrainingArea area, TrainingStep step, int workers, long cost,
                                          Instant requestedAt, TrainingStatus status, Instant resolvedAt, int trained,
                                          UUID refundRequestId, long refunded) {
        return new TrainingRequest(requestId, area, step, workers, cost, requestedAt, status, resolvedAt, trained,
                refundRequestId, refunded);
    }

    void train(int count, Instant now) {
        status = TrainingStatus.TRAINED;
        trained = count;
        resolvedAt = now;
    }

    void end(TrainingStatus outcome, Instant now) {
        status = outcome;
        resolvedAt = now;
    }

    void refunded(UUID refundId, long amount) {
        refundRequestId = refundId;
        refunded = amount;
    }

    /** {@code cost / workers}: what one worker of this request cost (the refund unit). */
    public long costPerWorker() {
        return cost / workers;
    }

    public boolean isPending() {
        return status == TrainingStatus.PAYMENT_PENDING;
    }

    public UUID requestId() { return requestId; }
    public TrainingArea area() { return area; }
    public TrainingStep step() { return step; }
    public int workers() { return workers; }
    public long cost() { return cost; }
    public Instant requestedAt() { return requestedAt; }
    public TrainingStatus status() { return status; }
    public Optional<Instant> resolvedAt() { return Optional.ofNullable(resolvedAt); }
    /** The workers actually trained; empty unless {@code TRAINED}. */
    public Optional<Integer> trainedWorkers() {
        return status == TrainingStatus.TRAINED ? Optional.of(trained) : Optional.empty();
    }
    public int trained() { return trained; }
    public Optional<UUID> refundRequestId() { return Optional.ofNullable(refundRequestId); }
    public long refunded() { return refunded; }
}
