package com.airlinemanager.staff.domain.model;

import com.airlinemanager.domaincore.Preconditions;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * One hiring of a {@link Workforce} (a child entity, decision D1): {@code workers} agency workers converted into
 * permanent staff for {@code cost} (paid once). {@code hired}: how many became permanent ({@code HIRED} only; fewer
 * than {@code workers} when the jobs shrank meanwhile, the rest refunded). {@code refundRequestId} and
 * {@code refunded}: the {@code staff.refund} credit, at most one per request.
 */
public final class HiringRequest {

    public static final String INVALID = "staff.invalid_hiring";

    private final UUID requestId;
    private final int workers;
    private final long cost;
    private final Instant requestedAt;
    private HiringStatus status;
    private Instant resolvedAt;
    private int hired;
    private UUID refundRequestId;
    private long refunded;

    private HiringRequest(UUID requestId, int workers, long cost, Instant requestedAt, HiringStatus status,
                          Instant resolvedAt, int hired, UUID refundRequestId, long refunded) {
        this.requestId = Preconditions.requireNonNull(requestId, INVALID, "requestId is required");
        Preconditions.require(workers >= 1 && cost > 0, INVALID, "workers and cost are positive");
        this.requestedAt = Preconditions.requireNonNull(requestedAt, INVALID, "requestedAt is required");
        this.status = Preconditions.requireNonNull(status, INVALID, "status is required");
        Preconditions.require((status == HiringStatus.PAYMENT_PENDING) == (resolvedAt == null), INVALID,
                "exactly a pending hiring is unresolved");
        Preconditions.require(hired >= 0 && hired <= workers && (status == HiringStatus.HIRED || hired == 0), INVALID,
                "only a hired request hired anyone, at most its workers");
        Preconditions.require((refundRequestId == null) == (refunded == 0) && refunded >= 0 && refunded <= cost,
                INVALID, "a refund has an id and an amount within the cost");
        this.workers = workers;
        this.cost = cost;
        this.resolvedAt = resolvedAt;
        this.hired = hired;
        this.refundRequestId = refundRequestId;
        this.refunded = refunded;
    }

    static HiringRequest request(UUID requestId, int workers, long cost, Instant now) {
        return new HiringRequest(requestId, workers, cost, now, HiringStatus.PAYMENT_PENDING, null, 0, null, 0);
    }

    /** Rehydrates from persistence. */
    public static HiringRequest restore(UUID requestId, int workers, long cost, Instant requestedAt,
                                        HiringStatus status, Instant resolvedAt, int hired, UUID refundRequestId,
                                        long refunded) {
        return new HiringRequest(requestId, workers, cost, requestedAt, status, resolvedAt, hired, refundRequestId,
                refunded);
    }

    void hire(int count, Instant now) {
        status = HiringStatus.HIRED;
        hired = count;
        resolvedAt = now;
    }

    void end(HiringStatus outcome, Instant now) {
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
        return status == HiringStatus.PAYMENT_PENDING;
    }

    public UUID requestId() { return requestId; }
    public int workers() { return workers; }
    public long cost() { return cost; }
    public Instant requestedAt() { return requestedAt; }
    public HiringStatus status() { return status; }
    public Optional<Instant> resolvedAt() { return Optional.ofNullable(resolvedAt); }
    public int hired() { return hired; }
    public Optional<UUID> refundRequestId() { return Optional.ofNullable(refundRequestId); }
    public long refunded() { return refunded; }
}
