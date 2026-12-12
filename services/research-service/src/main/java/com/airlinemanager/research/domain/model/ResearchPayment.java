package com.airlinemanager.research.domain.model;

import com.airlinemanager.domaincore.Preconditions;

import java.time.Instant;
import java.util.Optional;

/**
 * One R$ debit asked for a research (child of {@link PlayerResearch}). Every attempt is kept, so a late
 * answer to any of them is matched and, after a timeout, refunded once.
 */
public record ResearchPayment(RequestId requestId, ResearchId researchId, int attempt, long amount,
                              PaymentStatus status, Instant requestedAt, Instant resolvedAt,
                              RequestId refundRequestId) {

    public static final String INVALID = "research.invalid_payment";

    public ResearchPayment {
        Preconditions.requireNonNull(requestId, INVALID, "requestId is required");
        Preconditions.requireNonNull(researchId, INVALID, "researchId is required");
        Preconditions.require(attempt >= 1, INVALID, "attempt is at least 1");
        Preconditions.require(amount > 0, INVALID, "A payment is more than nothing");
        Preconditions.requireNonNull(status, INVALID, "status is required");
        Preconditions.requireNonNull(requestedAt, INVALID, "requestedAt is required");
        Preconditions.require((status == PaymentStatus.PENDING) == (resolvedAt == null), INVALID,
                "Exactly the pending payments are unresolved");
        Preconditions.require(refundRequestId == null || status == PaymentStatus.TIMED_OUT, INVALID,
                "Only a timed-out payment is refunded");
    }

    static ResearchPayment pending(RequestId requestId, ResearchId researchId, int attempt, long amount, Instant now) {
        return new ResearchPayment(requestId, researchId, attempt, amount, PaymentStatus.PENDING, now, null, null);
    }

    ResearchPayment resolved(PaymentStatus outcome, Instant now) {
        return new ResearchPayment(requestId, researchId, attempt, amount, outcome, requestedAt, now, null);
    }

    ResearchPayment refunded(RequestId refund) {
        return new ResearchPayment(requestId, researchId, attempt, amount, status, requestedAt, resolvedAt, refund);
    }

    public Optional<RequestId> refund() {
        return Optional.ofNullable(refundRequestId);
    }
}
