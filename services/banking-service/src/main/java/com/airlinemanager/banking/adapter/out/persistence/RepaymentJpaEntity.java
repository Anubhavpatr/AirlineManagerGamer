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

/** JPA mapping of {@code repayment}: a child of {@link LoanJpaEntity} (derived identity {@code (loan_id, repayment_no)}). */
@Entity
@Table(name = "repayment")
@IdClass(RepaymentJpaEntity.Key.class)
class RepaymentJpaEntity {

    @Id
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "loan_id", nullable = false)
    private LoanJpaEntity loan;

    @Id
    @Column(name = "repayment_no")
    private int repaymentNo;

    @Column(name = "request_id", nullable = false)
    private UUID requestId;

    @Column(name = "amount", nullable = false)
    private long amount;

    @Column(name = "full_repayment", nullable = false)
    private boolean fullRepayment;

    @Column(name = "status", nullable = false)
    private String status;

    @Column(name = "cancel_reason")
    private String cancelReason;

    @Column(name = "requested_at", nullable = false)
    private Instant requestedAt;

    @Column(name = "resolved_at")
    private Instant resolvedAt;

    @Column(name = "refund_request_id")
    private UUID refundRequestId;

    protected RepaymentJpaEntity() {
    }

    static RepaymentJpaEntity newRow(LoanJpaEntity loan, int repaymentNo, UUID requestId, long amount,
                                     boolean fullRepayment, Instant requestedAt) {
        RepaymentJpaEntity e = new RepaymentJpaEntity();
        e.loan = loan;
        e.repaymentNo = repaymentNo;
        e.requestId = requestId;
        e.amount = amount;
        e.fullRepayment = fullRepayment;
        e.requestedAt = requestedAt;
        return e;
    }

    void apply(String status, String cancelReason, Instant resolvedAt, UUID refundRequestId) {
        this.status = status;
        this.cancelReason = cancelReason;
        this.resolvedAt = resolvedAt;
        this.refundRequestId = refundRequestId;
    }

    int getRepaymentNo() { return repaymentNo; }
    UUID getRequestId() { return requestId; }
    long getAmount() { return amount; }
    boolean isFullRepayment() { return fullRepayment; }
    String getStatus() { return status; }
    String getCancelReason() { return cancelReason; }
    Instant getRequestedAt() { return requestedAt; }
    Instant getResolvedAt() { return resolvedAt; }
    UUID getRefundRequestId() { return refundRequestId; }

    /** Composite key; {@code loan} holds the parent's id (derived identity). */
    static class Key implements Serializable {
        private UUID loan;
        private int repaymentNo;

        Key() {
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Key k && Objects.equals(loan, k.loan) && repaymentNo == k.repaymentNo;
        }

        @Override
        public int hashCode() {
            return Objects.hash(loan, repaymentNo);
        }
    }
}
