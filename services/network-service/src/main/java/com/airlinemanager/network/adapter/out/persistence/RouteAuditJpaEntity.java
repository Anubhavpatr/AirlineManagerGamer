package com.airlinemanager.network.adapter.out.persistence;

import jakarta.persistence.AttributeOverride;
import jakarta.persistence.AttributeOverrides;
import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import org.springframework.data.domain.Persistable;

import java.time.Instant;
import java.util.UUID;

/** JPA mapping of {@code route_audit}. No {@code @Version}: locking is pessimistic (ADR 0001). */
@Entity
@Table(name = "route_audit")
class RouteAuditJpaEntity implements Persistable<UUID> {

    @Id
    @Column(name = "audit_id")
    private UUID auditId;

    @Column(name = "player_id", nullable = false, updatable = false)
    private UUID playerId;

    @Column(name = "hub_id", nullable = false, updatable = false)
    private UUID hubId;

    @Embedded
    @AttributeOverrides({
            @AttributeOverride(name = "iata", column = @Column(name = "origin_iata", nullable = false, updatable = false)),
            @AttributeOverride(name = "lat", column = @Column(name = "origin_lat", nullable = false, updatable = false)),
            @AttributeOverride(name = "lon", column = @Column(name = "origin_lon", nullable = false, updatable = false)),
            @AttributeOverride(name = "runwayCategory", column = @Column(name = "origin_runway_category", nullable = false, updatable = false)),
            @AttributeOverride(name = "annualPassengers", column = @Column(name = "origin_annual_passengers", nullable = false, updatable = false)),
            @AttributeOverride(name = "trafficStars", column = @Column(name = "origin_traffic_stars", nullable = false, updatable = false)),
            @AttributeOverride(name = "taxPerFlight", column = @Column(name = "origin_tax_per_flight", nullable = false, updatable = false))
    })
    private AirportMarketColumns origin;

    @Embedded
    @AttributeOverrides({
            @AttributeOverride(name = "iata", column = @Column(name = "destination_iata", nullable = false, updatable = false)),
            @AttributeOverride(name = "lat", column = @Column(name = "destination_lat", nullable = false, updatable = false)),
            @AttributeOverride(name = "lon", column = @Column(name = "destination_lon", nullable = false, updatable = false)),
            @AttributeOverride(name = "runwayCategory", column = @Column(name = "destination_runway_category", nullable = false, updatable = false)),
            @AttributeOverride(name = "annualPassengers", column = @Column(name = "destination_annual_passengers", nullable = false, updatable = false)),
            @AttributeOverride(name = "trafficStars", column = @Column(name = "destination_traffic_stars", nullable = false, updatable = false)),
            @AttributeOverride(name = "taxPerFlight", column = @Column(name = "destination_tax_per_flight", nullable = false, updatable = false))
    })
    private AirportMarketColumns destination;

    @Column(name = "distance_km", nullable = false, updatable = false)
    private long distanceKm;

    @Column(name = "cost", nullable = false, updatable = false)
    private long cost;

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

    @Column(name = "completed_at")
    private Instant completedAt;

    @Column(name = "cancelled_at")
    private Instant cancelledAt;

    @Column(name = "result_route_category")
    private Integer resultRouteCategory;

    @Column(name = "result_traffic_stars")
    private Integer resultTrafficStars;

    @Column(name = "result_tax_per_flight")
    private Long resultTaxPerFlight;

    @Column(name = "result_demand_economy")
    private Long resultDemandEconomy;

    @Column(name = "result_demand_business")
    private Long resultDemandBusiness;

    @Column(name = "result_demand_first")
    private Long resultDemandFirst;

    @Column(name = "result_gross_price")
    private Long resultGrossPrice;

    @Column(name = "result_discount_percent")
    private Integer resultDiscountPercent;

    @Column(name = "result_price")
    private Long resultPrice;

    @Column(name = "result_routes_opened_at_hub")
    private Integer resultRoutesOpenedAtHub;

    @Column(name = "result_next_discount_percent")
    private Integer resultNextDiscountPercent;

    /** Id is assigned by the domain, so tell Spring Data when to persist instead of merge. */
    @Transient
    private boolean isNew;

    protected RouteAuditJpaEntity() {
    }

    static RouteAuditJpaEntity newRow(UUID auditId, UUID playerId, UUID hubId, AirportMarketColumns origin,
                                      AirportMarketColumns destination, long distanceKm, long cost,
                                      UUID debitRequestId, Instant requestedAt) {
        RouteAuditJpaEntity e = new RouteAuditJpaEntity();
        e.auditId = auditId;
        e.playerId = playerId;
        e.hubId = hubId;
        e.origin = origin;
        e.destination = destination;
        e.distanceKm = distanceKm;
        e.cost = cost;
        e.debitRequestId = debitRequestId;
        e.requestedAt = requestedAt;
        e.isNew = true;
        return e;
    }

    /** The result columns, all null until the audit is completed. */
    record Result(int routeCategory, int trafficStars, long taxPerFlight, long demandEconomy, long demandBusiness,
                  long demandFirst, long grossPrice, int discountPercent, long price, int routesOpenedAtHub,
                  int nextDiscountPercent) {
    }

    /** The fields that change over an audit's life. */
    void apply(String status, String cancelReason, UUID refundRequestId, Instant completedAt, Instant cancelledAt,
               Result result) {
        this.status = status;
        this.cancelReason = cancelReason;
        this.refundRequestId = refundRequestId;
        this.completedAt = completedAt;
        this.cancelledAt = cancelledAt;
        this.resultRouteCategory = result == null ? null : result.routeCategory();
        this.resultTrafficStars = result == null ? null : result.trafficStars();
        this.resultTaxPerFlight = result == null ? null : result.taxPerFlight();
        this.resultDemandEconomy = result == null ? null : result.demandEconomy();
        this.resultDemandBusiness = result == null ? null : result.demandBusiness();
        this.resultDemandFirst = result == null ? null : result.demandFirst();
        this.resultGrossPrice = result == null ? null : result.grossPrice();
        this.resultDiscountPercent = result == null ? null : result.discountPercent();
        this.resultPrice = result == null ? null : result.price();
        this.resultRoutesOpenedAtHub = result == null ? null : result.routesOpenedAtHub();
        this.resultNextDiscountPercent = result == null ? null : result.nextDiscountPercent();
    }

    @PostLoad
    @PostPersist
    void markNotNew() {
        this.isNew = false;
    }

    @Override
    public UUID getId() { return auditId; }

    @Override
    public boolean isNew() { return isNew; }

    UUID getPlayerId() { return playerId; }
    UUID getHubId() { return hubId; }
    AirportMarketColumns getOrigin() { return origin; }
    AirportMarketColumns getDestination() { return destination; }
    long getDistanceKm() { return distanceKm; }
    long getCost() { return cost; }
    UUID getDebitRequestId() { return debitRequestId; }
    UUID getRefundRequestId() { return refundRequestId; }
    String getStatus() { return status; }
    String getCancelReason() { return cancelReason; }
    Instant getRequestedAt() { return requestedAt; }
    Instant getCompletedAt() { return completedAt; }
    Instant getCancelledAt() { return cancelledAt; }

    /** {@code null} unless the audit is completed. */
    Result getResult() {
        if (resultPrice == null) {
            return null;
        }
        return new Result(resultRouteCategory, resultTrafficStars, resultTaxPerFlight, resultDemandEconomy,
                resultDemandBusiness, resultDemandFirst, resultGrossPrice, resultDiscountPercent, resultPrice,
                resultRoutesOpenedAtHub, resultNextDiscountPercent);
    }
}
