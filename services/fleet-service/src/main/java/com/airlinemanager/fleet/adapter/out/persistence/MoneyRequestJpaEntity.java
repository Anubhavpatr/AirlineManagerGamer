package com.airlinemanager.fleet.adapter.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/** JPA mapping of {@code aircraft_money_request}, a child of {@link AircraftJpaEntity} (cascade). */
@Entity
@Table(name = "aircraft_money_request")
class MoneyRequestJpaEntity {

    @Id
    @Column(name = "request_id")
    private UUID requestId;

    @Column(name = "purpose", nullable = false, length = 20, updatable = false)
    private String purpose;

    @Column(name = "amount", nullable = false, updatable = false)
    private long amount;

    @Column(name = "state", nullable = false, length = 20)
    private String state;

    @Column(name = "requested_at", nullable = false, updatable = false)
    private Instant requestedAt;

    @Column(name = "resolved_at")
    private Instant resolvedAt;

    @Column(name = "refund_request_id")
    private UUID refundRequestId;

    protected MoneyRequestJpaEntity() {
    }

    static MoneyRequestJpaEntity newRow(UUID requestId, String purpose, long amount, Instant requestedAt) {
        MoneyRequestJpaEntity e = new MoneyRequestJpaEntity();
        e.requestId = requestId;
        e.purpose = purpose;
        e.amount = amount;
        e.requestedAt = requestedAt;
        return e;
    }

    void apply(String state, Instant resolvedAt, UUID refundRequestId) {
        this.state = state;
        this.resolvedAt = resolvedAt;
        this.refundRequestId = refundRequestId;
    }

    UUID getRequestId() { return requestId; }
    String getPurpose() { return purpose; }
    long getAmount() { return amount; }
    String getState() { return state; }
    Instant getRequestedAt() { return requestedAt; }
    Instant getResolvedAt() { return resolvedAt; }
    UUID getRefundRequestId() { return refundRequestId; }
}
