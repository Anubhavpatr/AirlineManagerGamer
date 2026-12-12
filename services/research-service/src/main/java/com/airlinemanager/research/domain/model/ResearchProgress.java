package com.airlinemanager.research.domain.model;

import com.airlinemanager.domaincore.Preconditions;

import java.time.Instant;
import java.util.Optional;

/**
 * A player's stored state of one item (child of {@link PlayerResearch}): {@code PAYMENT_PENDING},
 * {@code IN_PROGRESS} or {@code DONE}. {@code requestId} is the debit of the current attempt (null
 * when the item is free).
 */
public record ResearchProgress(ResearchId researchId, ItemStatus status, long cost, RequestId requestId,
                               Instant requestedAt, Instant startedAt, Instant completesAt, Instant completedAt) {

    public static final String INVALID = "research.invalid_progress";

    public ResearchProgress {
        Preconditions.requireNonNull(researchId, INVALID, "researchId is required");
        Preconditions.requireNonNull(status, INVALID, "status is required");
        Preconditions.require(status == ItemStatus.PAYMENT_PENDING || status == ItemStatus.IN_PROGRESS
                || status == ItemStatus.DONE, INVALID, "Only pending, running and done items are stored");
        Preconditions.require(cost >= 0, INVALID, "cost is not negative");
        Preconditions.requireNonNull(requestedAt, INVALID, "requestedAt is required");
        Preconditions.require((status == ItemStatus.PAYMENT_PENDING) == (startedAt == null), INVALID,
                "Exactly the pending items have not started");
        Preconditions.require((startedAt == null) == (completesAt == null), INVALID,
                "A started item has a completion time");
        Preconditions.require((status == ItemStatus.DONE) == (completedAt != null), INVALID,
                "Exactly the done items have completed");
        Preconditions.require(status != ItemStatus.PAYMENT_PENDING || requestId != null, INVALID,
                "A pending payment has a request id");
    }

    static ResearchProgress paymentPending(ResearchId id, long cost, RequestId requestId, Instant now) {
        return new ResearchProgress(id, ItemStatus.PAYMENT_PENDING, cost, requestId, now, null, null, null);
    }

    static ResearchProgress startedFree(ResearchId id, Instant now, Instant completesAt) {
        return new ResearchProgress(id, ItemStatus.IN_PROGRESS, 0, null, now, now, completesAt, null);
    }

    ResearchProgress started(Instant now, Instant completesAt) {
        return new ResearchProgress(researchId, ItemStatus.IN_PROGRESS, cost, requestId, requestedAt, now,
                completesAt, null);
    }

    ResearchProgress done(Instant now) {
        return new ResearchProgress(researchId, ItemStatus.DONE, cost, requestId, requestedAt, startedAt,
                completesAt, now);
    }

    public boolean isDueAt(Instant now) {
        return status == ItemStatus.IN_PROGRESS && !completesAt.isAfter(now);
    }

    public Optional<Instant> started() {
        return Optional.ofNullable(startedAt);
    }

    public Optional<Instant> completes() {
        return Optional.ofNullable(completesAt);
    }

    public Optional<Instant> completed() {
        return Optional.ofNullable(completedAt);
    }

    public Optional<RequestId> request() {
        return Optional.ofNullable(requestId);
    }
}
