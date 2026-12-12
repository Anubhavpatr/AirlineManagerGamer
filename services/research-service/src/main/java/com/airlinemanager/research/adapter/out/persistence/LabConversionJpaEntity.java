package com.airlinemanager.research.adapter.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import org.springframework.data.domain.Persistable;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** JPA mapping of a {@code lab_conversion} row. No {@code @Version} (ADR 0001). */
@Entity
@Table(name = "lab_conversion")
class LabConversionJpaEntity implements Persistable<UUID> {

    @Id
    @Column(name = "conversion_id")
    private UUID conversionId;

    @Column(name = "player_id", nullable = false)
    private UUID playerId;

    @Column(name = "game_day", nullable = false)
    private LocalDate gameDay;

    @Column(name = "rp", nullable = false)
    private long rp;

    @Column(name = "rate_per_mille", nullable = false)
    private int ratePerMille;

    @Column(name = "cash", nullable = false)
    private long cash;

    @Column(name = "status", nullable = false)
    private String status;

    @Column(name = "debit_request_id", nullable = false)
    private UUID debitRequestId;

    @Column(name = "credit_request_id", nullable = false)
    private UUID creditRequestId;

    @Column(name = "refund_request_id")
    private UUID refundRequestId;

    @Column(name = "cancel_reason")
    private String cancelReason;

    @Column(name = "requested_at", nullable = false)
    private Instant requestedAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    @Column(name = "cancelled_at")
    private Instant cancelledAt;

    @Transient
    private boolean isNew;

    protected LabConversionJpaEntity() {
    }

    static LabConversionJpaEntity newRow(UUID conversionId, UUID playerId, LocalDate gameDay, long rp, int ratePerMille,
                                         long cash, UUID debitRequestId, UUID creditRequestId, Instant requestedAt) {
        LabConversionJpaEntity e = new LabConversionJpaEntity();
        e.conversionId = conversionId;
        e.playerId = playerId;
        e.gameDay = gameDay;
        e.rp = rp;
        e.ratePerMille = ratePerMille;
        e.cash = cash;
        e.debitRequestId = debitRequestId;
        e.creditRequestId = creditRequestId;
        e.requestedAt = requestedAt;
        e.isNew = true;
        return e;
    }

    void apply(String status, UUID refundRequestId, String cancelReason, Instant completedAt, Instant cancelledAt) {
        this.status = status;
        this.refundRequestId = refundRequestId;
        this.cancelReason = cancelReason;
        this.completedAt = completedAt;
        this.cancelledAt = cancelledAt;
    }

    @Override
    public UUID getId() { return conversionId; }

    @Override
    public boolean isNew() { return isNew; }

    UUID getPlayerId() { return playerId; }
    LocalDate getGameDay() { return gameDay; }
    long getRp() { return rp; }
    int getRatePerMille() { return ratePerMille; }
    long getCash() { return cash; }
    String getStatus() { return status; }
    UUID getDebitRequestId() { return debitRequestId; }
    UUID getCreditRequestId() { return creditRequestId; }
    UUID getRefundRequestId() { return refundRequestId; }
    String getCancelReason() { return cancelReason; }
    Instant getRequestedAt() { return requestedAt; }
    Instant getCompletedAt() { return completedAt; }
    Instant getCancelledAt() { return cancelledAt; }
}
