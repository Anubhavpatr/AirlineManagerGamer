package com.airlinemanager.banking.adapter.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.io.Serializable;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/** JPA mapping of {@code installment}: a child of {@link LoanJpaEntity} (derived identity {@code (loan_id, installment_no)}). */
@Entity
@Table(name = "installment")
@IdClass(InstallmentJpaEntity.Key.class)
class InstallmentJpaEntity {

    @Id
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "loan_id", nullable = false)
    private LoanJpaEntity loan;

    @Id
    @Column(name = "installment_no")
    private int installmentNo;

    @Column(name = "request_id", nullable = false)
    private UUID requestId;

    @Column(name = "amount", nullable = false)
    private long amount;

    @Column(name = "penalty", nullable = false)
    private long penalty;

    @Column(name = "status", nullable = false)
    private String status;

    @Column(name = "due_at", nullable = false)
    private Instant dueAt;

    @Column(name = "requested_at", nullable = false)
    private Instant requestedAt;

    @Column(name = "resolved_at")
    private Instant resolvedAt;

    @Column(name = "refund_request_id")
    private UUID refundRequestId;

    protected InstallmentJpaEntity() {
    }

    static InstallmentJpaEntity newRow(LoanJpaEntity loan, int installmentNo, UUID requestId, long amount, Instant dueAt,
                                       Instant requestedAt) {
        InstallmentJpaEntity e = new InstallmentJpaEntity();
        e.loan = loan;
        e.installmentNo = installmentNo;
        e.requestId = requestId;
        e.amount = amount;
        e.dueAt = dueAt;
        e.requestedAt = requestedAt;
        return e;
    }

    void apply(long penalty, String status, Instant resolvedAt, UUID refundRequestId) {
        this.penalty = penalty;
        this.status = status;
        this.resolvedAt = resolvedAt;
        this.refundRequestId = refundRequestId;
    }

    int getInstallmentNo() { return installmentNo; }
    UUID getRequestId() { return requestId; }
    long getAmount() { return amount; }
    long getPenalty() { return penalty; }
    String getStatus() { return status; }
    Instant getDueAt() { return dueAt; }
    Instant getRequestedAt() { return requestedAt; }
    Instant getResolvedAt() { return resolvedAt; }
    UUID getRefundRequestId() { return refundRequestId; }

    /** Composite key; {@code loan} holds the parent's id (derived identity). */
    static class Key implements Serializable {
        private UUID loan;
        private int installmentNo;

        Key() {
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Key k && Objects.equals(loan, k.loan) && installmentNo == k.installmentNo;
        }

        @Override
        public int hashCode() {
            return Objects.hash(loan, installmentNo);
        }
    }
}
