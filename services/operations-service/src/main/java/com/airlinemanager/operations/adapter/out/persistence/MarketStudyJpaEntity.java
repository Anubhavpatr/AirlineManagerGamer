package com.airlinemanager.operations.adapter.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.springframework.data.domain.Persistable;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** JPA mapping of {@code market_study}; the result is JSON written by {@link MarketStudyPersistenceAdapter}. */
@Entity
@Table(name = "market_study")
class MarketStudyJpaEntity implements Persistable<UUID> {

    @Id
    @Column(name = "study_id")
    private UUID studyId;

    @Column(name = "player_id", nullable = false)
    private UUID playerId;

    @Column(name = "kind", nullable = false)
    private String kind;

    @Column(name = "route_id")
    private UUID routeId;

    @Column(name = "from_iata", nullable = false)
    private String fromIata;

    @Column(name = "to_iata", nullable = false)
    private String toIata;

    @Column(name = "distance_km", nullable = false)
    private long distanceKm;

    @Column(name = "from_size", nullable = false)
    private short fromSize;

    @Column(name = "to_size", nullable = false)
    private short toSize;

    @Column(name = "economy_fare")
    private Long economyFare;

    @Column(name = "business_fare")
    private Long businessFare;

    @Column(name = "first_fare")
    private Long firstFare;

    @Column(name = "cost", nullable = false)
    private long cost;

    /** Round 8 (V2): the fee before the research discount, and the discount. */
    @Column(name = "base_cost", nullable = false)
    private long baseCost;

    @Column(name = "discount_percent", nullable = false)
    private short discountPercent;

    @Column(name = "debit_request_id", nullable = false)
    private UUID debitRequestId;

    @Column(name = "status", nullable = false)
    private String status;

    @Column(name = "cancel_reason")
    private String cancelReason;

    @Column(name = "refund_request_id")
    private UUID refundRequestId;

    @Column(name = "requested_at", nullable = false)
    private Instant requestedAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    @Column(name = "cancelled_at")
    private Instant cancelledAt;

    @Column(name = "game_day")
    private LocalDate gameDay;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "result", columnDefinition = "jsonb")
    private String result;

    @Transient
    private boolean isNew;

    protected MarketStudyJpaEntity() {
    }

    static MarketStudyJpaEntity newRow(UUID studyId, UUID playerId, String kind, UUID routeId, String fromIata,
                                       String toIata, long distanceKm, int fromSize, int toSize, Long economyFare,
                                       Long businessFare, Long firstFare, long cost, long baseCost,
                                       int discountPercent, UUID debitRequestId, Instant requestedAt) {
        MarketStudyJpaEntity e = new MarketStudyJpaEntity();
        e.studyId = studyId;
        e.playerId = playerId;
        e.kind = kind;
        e.routeId = routeId;
        e.fromIata = fromIata;
        e.toIata = toIata;
        e.distanceKm = distanceKm;
        e.fromSize = (short) fromSize;
        e.toSize = (short) toSize;
        e.economyFare = economyFare;
        e.businessFare = businessFare;
        e.firstFare = firstFare;
        e.cost = cost;
        e.baseCost = baseCost;
        e.discountPercent = (short) discountPercent;
        e.debitRequestId = debitRequestId;
        e.requestedAt = requestedAt;
        e.isNew = true;
        return e;
    }

    void apply(String status, String cancelReason, UUID refundRequestId, Instant completedAt, Instant cancelledAt,
               LocalDate gameDay, String result) {
        this.status = status;
        this.cancelReason = cancelReason;
        this.refundRequestId = refundRequestId;
        this.completedAt = completedAt;
        this.cancelledAt = cancelledAt;
        this.gameDay = gameDay;
        this.result = result;
    }

    @Override
    public UUID getId() { return studyId; }

    @Override
    public boolean isNew() { return isNew; }

    UUID getPlayerId() { return playerId; }
    String getKind() { return kind; }
    UUID getRouteId() { return routeId; }
    String getFromIata() { return fromIata; }
    String getToIata() { return toIata; }
    long getDistanceKm() { return distanceKm; }
    int getFromSize() { return fromSize; }
    int getToSize() { return toSize; }
    Long getEconomyFare() { return economyFare; }
    Long getBusinessFare() { return businessFare; }
    Long getFirstFare() { return firstFare; }
    long getCost() { return cost; }
    long getBaseCost() { return baseCost; }
    short getDiscountPercent() { return discountPercent; }
    UUID getDebitRequestId() { return debitRequestId; }
    String getStatus() { return status; }
    String getCancelReason() { return cancelReason; }
    UUID getRefundRequestId() { return refundRequestId; }
    Instant getRequestedAt() { return requestedAt; }
    Instant getCompletedAt() { return completedAt; }
    Instant getCancelledAt() { return cancelledAt; }
    LocalDate getGameDay() { return gameDay; }
    String getResult() { return result; }
}
