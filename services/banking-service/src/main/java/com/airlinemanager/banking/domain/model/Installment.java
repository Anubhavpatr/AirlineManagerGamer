package com.airlinemanager.banking.domain.model;

import com.airlinemanager.domaincore.Preconditions;

import java.time.Instant;
import java.util.Optional;

/**
 * One installment attempt of a {@link Loan} (child entity, changed only through the loan). Each
 * attempt has its own number and wallet request id; a retry after a miss is the next number.
 */
public final class Installment {

    private final int number;
    private final RequestId requestId;
    private final long amount;
    private final Instant dueAt;
    private final Instant requestedAt;
    private long penalty;
    private InstallmentStatus status;
    private Instant resolvedAt;
    private RequestId refundRequestId;

    private Installment(int number, RequestId requestId, long amount, Instant dueAt, Instant requestedAt, long penalty,
                        InstallmentStatus status, Instant resolvedAt, RequestId refundRequestId) {
        Preconditions.require(number >= 1, Loan.INVALID, "installment numbers start at 1");
        this.requestId = Preconditions.requireNonNull(requestId, Loan.INVALID, "requestId is required");
        Preconditions.require(amount > 0, Loan.INVALID, "an installment is positive");
        this.dueAt = Preconditions.requireNonNull(dueAt, Loan.INVALID, "dueAt is required");
        this.requestedAt = Preconditions.requireNonNull(requestedAt, Loan.INVALID, "requestedAt is required");
        this.status = Preconditions.requireNonNull(status, Loan.INVALID, "status is required");
        Preconditions.require(penalty >= 0 && (penalty == 0 || status == InstallmentStatus.MISSED), Loan.INVALID,
                "only a missed installment has a penalty");
        Preconditions.require((status == InstallmentStatus.PENDING) == (resolvedAt == null), Loan.INVALID,
                "exactly the resolved installments have resolvedAt");
        Preconditions.require(refundRequestId == null || status == InstallmentStatus.TIMED_OUT, Loan.INVALID,
                "only a timed-out installment is refunded");
        this.number = number;
        this.amount = amount;
        this.penalty = penalty;
        this.resolvedAt = resolvedAt;
        this.refundRequestId = refundRequestId;
    }

    static Installment request(int number, RequestId requestId, long amount, Instant dueAt, Instant now) {
        return new Installment(number, requestId, amount, dueAt, now, 0, InstallmentStatus.PENDING, null, null);
    }

    public static Installment restore(int number, RequestId requestId, long amount, Instant dueAt, Instant requestedAt,
                                      long penalty, InstallmentStatus status, Instant resolvedAt,
                                      RequestId refundRequestId) {
        return new Installment(number, requestId, amount, dueAt, requestedAt, penalty, status, resolvedAt,
                refundRequestId);
    }

    void paid(Instant now) {
        status = InstallmentStatus.PAID;
        resolvedAt = now;
    }

    void missed(long penaltyAdded, Instant now) {
        status = InstallmentStatus.MISSED;
        penalty = penaltyAdded;
        resolvedAt = now;
    }

    void timedOut(Instant now) {
        status = InstallmentStatus.TIMED_OUT;
        resolvedAt = now;
    }

    void refunded(RequestId refund) {
        refundRequestId = refund;
    }

    public int number() { return number; }
    public RequestId requestId() { return requestId; }
    public long amount() { return amount; }
    public long penalty() { return penalty; }
    public InstallmentStatus status() { return status; }
    /** Game instant the attempt was due. */
    public Instant dueAt() { return dueAt; }
    public Instant requestedAt() { return requestedAt; }
    public Optional<Instant> resolvedAt() { return Optional.ofNullable(resolvedAt); }
    public Optional<RequestId> refundRequestId() { return Optional.ofNullable(refundRequestId); }
}
