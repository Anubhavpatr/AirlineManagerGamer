package com.airlinemanager.research.adapter.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

import java.time.Instant;
import java.util.UUID;

/** A {@code research_payment} row, child of {@code player_research}. */
@Embeddable
class ResearchPaymentEmbeddable {

    @Column(name = "request_id", nullable = false)
    private UUID requestId;

    @Column(name = "research_id", nullable = false)
    private String researchId;

    @Column(name = "attempt", nullable = false)
    private int attempt;

    @Column(name = "amount", nullable = false)
    private long amount;

    @Column(name = "status", nullable = false)
    private String status;

    @Column(name = "requested_at", nullable = false)
    private Instant requestedAt;

    @Column(name = "resolved_at")
    private Instant resolvedAt;

    @Column(name = "refund_request_id")
    private UUID refundRequestId;

    protected ResearchPaymentEmbeddable() {
    }

    ResearchPaymentEmbeddable(UUID requestId, String researchId, int attempt, long amount, String status,
                              Instant requestedAt, Instant resolvedAt, UUID refundRequestId) {
        this.requestId = requestId;
        this.researchId = researchId;
        this.attempt = attempt;
        this.amount = amount;
        this.status = status;
        this.requestedAt = requestedAt;
        this.resolvedAt = resolvedAt;
        this.refundRequestId = refundRequestId;
    }

    UUID getRequestId() { return requestId; }
    String getResearchId() { return researchId; }
    int getAttempt() { return attempt; }
    long getAmount() { return amount; }
    String getStatus() { return status; }
    Instant getRequestedAt() { return requestedAt; }
    Instant getResolvedAt() { return resolvedAt; }
    UUID getRefundRequestId() { return refundRequestId; }
}
