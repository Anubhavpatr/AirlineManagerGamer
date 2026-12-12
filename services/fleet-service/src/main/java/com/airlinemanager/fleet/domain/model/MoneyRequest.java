package com.airlinemanager.fleet.domain.model;

import com.airlinemanager.domaincore.Preconditions;

import java.time.Duration;
import java.time.Instant;

/**
 * A debit (purchase, check) or credit (sale) fleet-service asked of the wallet for one aircraft (child entity of {@link Aircraft}).
 * Immutable: the aircraft replaces it on every state change.
 *
 * @param refundRequestId set once a late payment of an expired request was refunded
 */
public record MoneyRequest(RequestId requestId, RequestPurpose purpose, Money amount, RequestState state,
                           Instant requestedAt, Instant resolvedAt, RequestId refundRequestId) {

    public static final String INVALID = "fleet.invalid_money_request";

    public MoneyRequest {
        Preconditions.requireNonNull(requestId, INVALID, "requestId is required");
        Preconditions.requireNonNull(purpose, INVALID, "purpose is required");
        Preconditions.requireNonNull(amount, INVALID, "amount is required");
        Preconditions.require(amount.currency() == Currency.CASH && amount.amount() > 0, INVALID,
                "A money request is a positive CASH amount");
        Preconditions.requireNonNull(state, INVALID, "state is required");
        Preconditions.requireNonNull(requestedAt, INVALID, "requestedAt is required");
        Preconditions.require((state == RequestState.PENDING) == (resolvedAt == null), INVALID,
                "Exactly the resolved requests have resolvedAt");
        Preconditions.require(refundRequestId == null || state == RequestState.EXPIRED, INVALID,
                "Only an expired request can be refunded");
    }

    public static MoneyRequest pending(RequestId requestId, RequestPurpose purpose, Money amount, Instant now) {
        return new MoneyRequest(requestId, purpose, amount, RequestState.PENDING, now, null, null);
    }

    /**
     * A request that needs no answer: the sale's credit, which the wallet cannot reject (ADR 0020). It
     * is recorded {@code PAID} at once, so it is never pending and never expires.
     */
    public static MoneyRequest settled(RequestId requestId, RequestPurpose purpose, Money amount, Instant now) {
        return new MoneyRequest(requestId, purpose, amount, RequestState.PAID, now, now, null);
    }

    public boolean isPending() {
        return state == RequestState.PENDING;
    }

    public boolean isOverdue(Instant now, Duration timeout) {
        return isPending() && !requestedAt.plus(timeout).isAfter(now);
    }

    MoneyRequest resolve(RequestState newState, Instant now) {
        return new MoneyRequest(requestId, purpose, amount, newState, requestedAt, now, null);
    }

    MoneyRequest refunded(RequestId refund) {
        return new MoneyRequest(requestId, purpose, amount, state, requestedAt, resolvedAt, refund);
    }
}
