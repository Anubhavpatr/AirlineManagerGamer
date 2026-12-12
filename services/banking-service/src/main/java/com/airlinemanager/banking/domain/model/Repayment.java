package com.airlinemanager.banking.domain.model;

import com.airlinemanager.domaincore.Preconditions;

import java.time.Instant;
import java.util.Optional;

/** A repayment the player asked for (child entity of a {@link Loan}). */
public final class Repayment {

    private final int number;
    private final RequestId requestId;
    private final long amount;
    private final boolean full;
    private final Instant requestedAt;
    private RepaymentStatus status;
    private String cancelReason;
    private Instant resolvedAt;
    private RequestId refundRequestId;

    private Repayment(int number, RequestId requestId, long amount, boolean full, Instant requestedAt,
                      RepaymentStatus status, String cancelReason, Instant resolvedAt, RequestId refundRequestId) {
        Preconditions.require(number >= 1, Loan.INVALID, "repayment numbers start at 1");
        this.requestId = Preconditions.requireNonNull(requestId, Loan.INVALID, "requestId is required");
        Preconditions.require(amount > 0, Loan.INVALID, "a repayment is positive");
        this.requestedAt = Preconditions.requireNonNull(requestedAt, Loan.INVALID, "requestedAt is required");
        this.status = Preconditions.requireNonNull(status, Loan.INVALID, "status is required");
        Preconditions.require((status == RepaymentStatus.PENDING) == (resolvedAt == null), Loan.INVALID,
                "exactly the resolved repayments have resolvedAt");
        Preconditions.require((status == RepaymentStatus.REJECTED || status == RepaymentStatus.CANCELLED)
                == (cancelReason != null), Loan.INVALID, "exactly the rejected or cancelled repayments have a reason");
        Preconditions.require(refundRequestId == null || status == RepaymentStatus.CANCELLED, Loan.INVALID,
                "only a cancelled repayment is refunded");
        this.number = number;
        this.amount = amount;
        this.full = full;
        this.cancelReason = cancelReason;
        this.resolvedAt = resolvedAt;
        this.refundRequestId = refundRequestId;
    }

    static Repayment request(int number, RequestId requestId, long amount, boolean full, Instant now) {
        return new Repayment(number, requestId, amount, full, now, RepaymentStatus.PENDING, null, null, null);
    }

    public static Repayment restore(int number, RequestId requestId, long amount, boolean full, Instant requestedAt,
                                    RepaymentStatus status, String cancelReason, Instant resolvedAt,
                                    RequestId refundRequestId) {
        return new Repayment(number, requestId, amount, full, requestedAt, status, cancelReason, resolvedAt,
                refundRequestId);
    }

    void paid(Instant now) {
        status = RepaymentStatus.PAID;
        resolvedAt = now;
    }

    void end(RepaymentStatus endStatus, String reason, Instant now) {
        status = endStatus;
        cancelReason = reason;
        resolvedAt = now;
    }

    void refunded(RequestId refund) {
        refundRequestId = refund;
    }

    public int number() { return number; }
    public RequestId requestId() { return requestId; }
    public long amount() { return amount; }
    /** Asked as "repay all" (the exact remainder at the time). */
    public boolean full() { return full; }
    public Instant requestedAt() { return requestedAt; }
    public RepaymentStatus status() { return status; }
    public Optional<String> cancelReason() { return Optional.ofNullable(cancelReason); }
    public Optional<Instant> resolvedAt() { return Optional.ofNullable(resolvedAt); }
    public Optional<RequestId> refundRequestId() { return Optional.ofNullable(refundRequestId); }
}
