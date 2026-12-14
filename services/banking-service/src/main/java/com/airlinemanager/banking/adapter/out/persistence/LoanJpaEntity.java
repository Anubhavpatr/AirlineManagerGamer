package com.airlinemanager.banking.adapter.out.persistence;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import org.hibernate.annotations.BatchSize;
import org.springframework.data.domain.Persistable;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** JPA mapping of {@code loan} with its {@code installment} and {@code repayment} child rows. No {@code @Version} (ADR 0001). */
@Entity
@Table(name = "loan")
class LoanJpaEntity implements Persistable<UUID> {

    @Id
    @Column(name = "loan_id")
    private UUID loanId;

    @Column(name = "player_id", nullable = false)
    private UUID playerId;

    @Column(name = "bank_id", nullable = false)
    private String bankId;

    @Column(name = "principal", nullable = false)
    private long principal;

    @Column(name = "annual_rate_bp", nullable = false)
    private int annualRateBp;

    @Column(name = "charges", nullable = false)
    private long charges;

    @Column(name = "total", nullable = false)
    private long total;

    @Column(name = "term_weeks", nullable = false)
    private int termWeeks;

    @Column(name = "weekly_payment", nullable = false)
    private long weeklyPayment;

    @Column(name = "remaining", nullable = false)
    private long remaining;

    @Column(name = "weeks_left", nullable = false)
    private int weeksLeft;

    @Column(name = "status", nullable = false)
    private String status;

    @Column(name = "consecutive_misses", nullable = false)
    private int consecutiveMisses;

    @Column(name = "disburse_request_id", nullable = false)
    private UUID disburseRequestId;

    @Column(name = "disbursement_resends", nullable = false)
    private int disbursementResends;

    @Column(name = "requested_at", nullable = false)
    private Instant requestedAt;

    @Column(name = "disbursed_at")
    private Instant disbursedAt;

    @Column(name = "scheduled_due_at")
    private Instant scheduledDueAt;

    @Column(name = "next_attempt_at")
    private Instant nextAttemptAt;

    @Column(name = "closed_at")
    private Instant closedAt;

    @Column(name = "defaulted_at")
    private Instant defaultedAt;

    @Column(name = "pending_request_id")
    private UUID pendingRequestId;

    @Column(name = "pending_kind")
    private String pendingKind;

    @Column(name = "pending_since")
    private Instant pendingSince;

    /** Round 12: {@code EXPRESS} or {@code MARKET}; written once at insert. */
    @Column(name = "kind", nullable = false)
    private String kind = "EXPRESS";

    @OneToMany(mappedBy = "loan", cascade = CascadeType.ALL)
    @OrderBy("installmentNo")
    @BatchSize(size = 25)
    private List<InstallmentJpaEntity> installments = new ArrayList<>();

    @OneToMany(mappedBy = "loan", cascade = CascadeType.ALL)
    @OrderBy("repaymentNo")
    @BatchSize(size = 25)
    private List<RepaymentJpaEntity> repayments = new ArrayList<>();

    @Transient
    private boolean isNew;

    protected LoanJpaEntity() {
    }

    static LoanJpaEntity newRow(UUID loanId, UUID playerId, String bankId, long principal, int annualRateBp,
                                long charges, long total, int termWeeks, UUID disburseRequestId, Instant requestedAt) {
        LoanJpaEntity e = new LoanJpaEntity();
        e.loanId = loanId;
        e.playerId = playerId;
        e.bankId = bankId;
        e.principal = principal;
        e.annualRateBp = annualRateBp;
        e.charges = charges;
        e.total = total;
        e.termWeeks = termWeeks;
        e.disburseRequestId = disburseRequestId;
        e.requestedAt = requestedAt;
        e.isNew = true;
        return e;
    }

    LoanJpaEntity withKind(String kind) {
        this.kind = kind;
        return this;
    }

    @SuppressWarnings("java:S107")
    void apply(String status, long weeklyPayment, long remaining, int weeksLeft, int consecutiveMisses,
               int disbursementResends, Instant disbursedAt, Instant scheduledDueAt, Instant nextAttemptAt,
               Instant closedAt, Instant defaultedAt, UUID pendingRequestId, String pendingKind, Instant pendingSince) {
        this.status = status;
        this.weeklyPayment = weeklyPayment;
        this.remaining = remaining;
        this.weeksLeft = weeksLeft;
        this.consecutiveMisses = consecutiveMisses;
        this.disbursementResends = disbursementResends;
        this.disbursedAt = disbursedAt;
        this.scheduledDueAt = scheduledDueAt;
        this.nextAttemptAt = nextAttemptAt;
        this.closedAt = closedAt;
        this.defaultedAt = defaultedAt;
        this.pendingRequestId = pendingRequestId;
        this.pendingKind = pendingKind;
        this.pendingSince = pendingSince;
    }

    /** Charges and total grow with an extension (round 10, B2); {@code total = principal + charges} holds. */
    void applyAmounts(long charges, long total) {
        this.charges = charges;
        this.total = total;
    }

    @Override
    public UUID getId() { return loanId; }

    @Override
    public boolean isNew() { return isNew; }

    UUID getPlayerId() { return playerId; }
    String getBankId() { return bankId; }
    long getPrincipal() { return principal; }
    int getAnnualRateBp() { return annualRateBp; }
    long getCharges() { return charges; }
    long getTotal() { return total; }
    int getTermWeeks() { return termWeeks; }
    long getWeeklyPayment() { return weeklyPayment; }
    long getRemaining() { return remaining; }
    int getWeeksLeft() { return weeksLeft; }
    String getStatus() { return status; }
    int getConsecutiveMisses() { return consecutiveMisses; }
    UUID getDisburseRequestId() { return disburseRequestId; }
    int getDisbursementResends() { return disbursementResends; }
    Instant getRequestedAt() { return requestedAt; }
    Instant getDisbursedAt() { return disbursedAt; }
    Instant getScheduledDueAt() { return scheduledDueAt; }
    Instant getNextAttemptAt() { return nextAttemptAt; }
    Instant getClosedAt() { return closedAt; }
    Instant getDefaultedAt() { return defaultedAt; }
    UUID getPendingRequestId() { return pendingRequestId; }
    String getPendingKind() { return pendingKind; }
    Instant getPendingSince() { return pendingSince; }
    String getKind() { return kind; }
    List<InstallmentJpaEntity> getInstallments() { return installments; }
    List<RepaymentJpaEntity> getRepayments() { return repayments; }
}
