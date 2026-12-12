package com.airlinemanager.research.adapter.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

import java.time.Instant;
import java.util.UUID;

/** A {@code research_progress} row, child of {@code player_research}. */
@Embeddable
class ResearchProgressEmbeddable {

    @Column(name = "research_id", nullable = false)
    private String researchId;

    @Column(name = "status", nullable = false)
    private String status;

    @Column(name = "cost", nullable = false)
    private long cost;

    @Column(name = "request_id")
    private UUID requestId;

    @Column(name = "requested_at", nullable = false)
    private Instant requestedAt;

    @Column(name = "started_at")
    private Instant startedAt;

    @Column(name = "completes_at")
    private Instant completesAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    protected ResearchProgressEmbeddable() {
    }

    ResearchProgressEmbeddable(String researchId, String status, long cost, UUID requestId, Instant requestedAt,
                               Instant startedAt, Instant completesAt, Instant completedAt) {
        this.researchId = researchId;
        this.status = status;
        this.cost = cost;
        this.requestId = requestId;
        this.requestedAt = requestedAt;
        this.startedAt = startedAt;
        this.completesAt = completesAt;
        this.completedAt = completedAt;
    }

    String getResearchId() { return researchId; }
    String getStatus() { return status; }
    long getCost() { return cost; }
    UUID getRequestId() { return requestId; }
    Instant getRequestedAt() { return requestedAt; }
    Instant getStartedAt() { return startedAt; }
    Instant getCompletesAt() { return completesAt; }
    Instant getCompletedAt() { return completedAt; }
}
