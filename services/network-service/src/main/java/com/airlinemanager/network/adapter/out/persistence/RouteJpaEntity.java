package com.airlinemanager.network.adapter.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import org.springframework.data.domain.Persistable;

import java.time.Instant;
import java.util.UUID;

/** JPA mapping of {@code route}. No {@code @Version}: locking is pessimistic (ADR 0001). */
@Entity
@Table(name = "route")
class RouteJpaEntity implements Persistable<UUID> {

    @Id
    @Column(name = "route_id")
    private UUID routeId;

    @Column(name = "player_id", nullable = false, updatable = false)
    private UUID playerId;

    /** Null for routes requested before routes started at hubs (ADR 0015). */
    @Column(name = "hub_id", updatable = false)
    private UUID hubId;

    @Column(name = "origin_iata", nullable = false, length = 3, updatable = false)
    private String originIata;

    @Column(name = "origin_lat", nullable = false, updatable = false)
    private double originLat;

    @Column(name = "origin_lon", nullable = false, updatable = false)
    private double originLon;

    @Column(name = "destination_iata", nullable = false, length = 3, updatable = false)
    private String destinationIata;

    @Column(name = "destination_lat", nullable = false, updatable = false)
    private double destinationLat;

    @Column(name = "destination_lon", nullable = false, updatable = false)
    private double destinationLon;

    @Column(name = "pair_first", nullable = false, length = 3, updatable = false)
    private String pairFirst;

    @Column(name = "pair_second", nullable = false, length = 3, updatable = false)
    private String pairSecond;

    @Column(name = "distance_km", nullable = false, updatable = false)
    private long distanceKm;

    @Column(name = "opening_cost", nullable = false, updatable = false)
    private long openingCost;

    /** Nullable only for rows a previous app version wrote during a rolling deploy (read as the cost). */
    @Column(name = "gross_cost", updatable = false)
    private Long grossCost;

    /** Nullable only for rows a previous app version wrote during a rolling deploy (read as 0). */
    @Column(name = "discount_percent", updatable = false)
    private Integer discountPercent;

    /** ADR 0023: null for routes requested before round 7 or when World sent no size. */
    @Column(name = "from_market_size", updatable = false)
    private Integer fromMarketSize;

    @Column(name = "to_market_size", updatable = false)
    private Integer toMarketSize;

    @Column(name = "debit_request_id", nullable = false, updatable = false)
    private UUID debitRequestId;

    @Column(name = "refund_request_id")
    private UUID refundRequestId;

    @Column(name = "status", nullable = false, length = 20)
    private String status;

    @Column(name = "cancel_reason", length = 100)
    private String cancelReason;

    @Column(name = "requested_at", nullable = false, updatable = false)
    private Instant requestedAt;

    @Column(name = "opened_at")
    private Instant openedAt;

    @Column(name = "cancelled_at")
    private Instant cancelledAt;

    @Column(name = "closed_at")
    private Instant closedAt;

    /** Id is assigned by the domain, so tell Spring Data when to persist instead of merge. */
    @Transient
    private boolean isNew;

    protected RouteJpaEntity() {
    }

    static RouteJpaEntity newRow(UUID routeId, UUID playerId, UUID hubId, String originIata, double originLat,
                                 double originLon, String destinationIata, double destinationLat,
                                 double destinationLon, String pairFirst, String pairSecond, long distanceKm,
                                 long openingCost, long grossCost, int discountPercent, Integer fromMarketSize,
                                 Integer toMarketSize, UUID debitRequestId, Instant requestedAt) {
        RouteJpaEntity e = new RouteJpaEntity();
        e.routeId = routeId;
        e.playerId = playerId;
        e.hubId = hubId;
        e.originIata = originIata;
        e.originLat = originLat;
        e.originLon = originLon;
        e.destinationIata = destinationIata;
        e.destinationLat = destinationLat;
        e.destinationLon = destinationLon;
        e.pairFirst = pairFirst;
        e.pairSecond = pairSecond;
        e.distanceKm = distanceKm;
        e.openingCost = openingCost;
        e.grossCost = grossCost;
        e.discountPercent = discountPercent;
        e.fromMarketSize = fromMarketSize;
        e.toMarketSize = toMarketSize;
        e.debitRequestId = debitRequestId;
        e.requestedAt = requestedAt;
        e.isNew = true;
        return e;
    }

    /** The fields that change over a route's life. */
    void apply(String status, String cancelReason, UUID refundRequestId, Instant openedAt, Instant cancelledAt,
               Instant closedAt) {
        this.status = status;
        this.cancelReason = cancelReason;
        this.refundRequestId = refundRequestId;
        this.openedAt = openedAt;
        this.cancelledAt = cancelledAt;
        this.closedAt = closedAt;
    }

    @PostLoad
    @PostPersist
    void markNotNew() {
        this.isNew = false;
    }

    @Override
    public UUID getId() { return routeId; }

    @Override
    public boolean isNew() { return isNew; }

    UUID getPlayerId() { return playerId; }
    Integer getFromMarketSize() { return fromMarketSize; }
    Integer getToMarketSize() { return toMarketSize; }
    UUID getHubId() { return hubId; }
    String getOriginIata() { return originIata; }
    double getOriginLat() { return originLat; }
    double getOriginLon() { return originLon; }
    String getDestinationIata() { return destinationIata; }
    double getDestinationLat() { return destinationLat; }
    double getDestinationLon() { return destinationLon; }
    long getDistanceKm() { return distanceKm; }
    long getOpeningCost() { return openingCost; }
    Long getGrossCost() { return grossCost; }
    Integer getDiscountPercent() { return discountPercent; }
    UUID getDebitRequestId() { return debitRequestId; }
    UUID getRefundRequestId() { return refundRequestId; }
    String getStatus() { return status; }
    String getCancelReason() { return cancelReason; }
    Instant getRequestedAt() { return requestedAt; }
    Instant getOpenedAt() { return openedAt; }
    Instant getCancelledAt() { return cancelledAt; }
    Instant getClosedAt() { return closedAt; }
}
