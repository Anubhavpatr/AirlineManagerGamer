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

/** JPA mapping of {@code hub}. No {@code @Version}: locking is pessimistic (ADR 0001). */
@Entity
@Table(name = "hub")
class HubJpaEntity implements Persistable<UUID> {

    @Id
    @Column(name = "hub_id")
    private UUID hubId;

    @Column(name = "player_id", nullable = false, updatable = false)
    private UUID playerId;

    @Column(name = "iata", nullable = false, length = 3, updatable = false)
    private String iata;

    @Column(name = "name", nullable = false, length = 200, updatable = false)
    private String name;

    @Column(name = "city", nullable = false, length = 200, updatable = false)
    private String city;

    @Column(name = "country_code", nullable = false, length = 2, updatable = false)
    private String countryCode;

    @Column(name = "country_name", length = 200, updatable = false)
    private String countryName;

    @Column(name = "continent", length = 2, updatable = false)
    private String continent;

    @Column(name = "latitude", nullable = false, updatable = false)
    private double latitude;

    @Column(name = "longitude", nullable = false, updatable = false)
    private double longitude;

    @Column(name = "runway_category", nullable = false, updatable = false)
    private int runwayCategory;

    @Column(name = "annual_passengers", nullable = false, updatable = false)
    private long annualPassengers;

    @Column(name = "traffic_stars", nullable = false, updatable = false)
    private int trafficStars;

    @Column(name = "tax_per_flight", nullable = false, updatable = false)
    private long taxPerFlight;

    @Column(name = "price", nullable = false, updatable = false)
    private long price;

    @Column(name = "free", nullable = false, updatable = false)
    private boolean free;

    @Column(name = "debit_request_id", updatable = false)
    private UUID debitRequestId;

    @Column(name = "refund_request_id")
    private UUID refundRequestId;

    @Column(name = "status", nullable = false, length = 20)
    private String status;

    @Column(name = "cancel_reason", length = 100)
    private String cancelReason;

    @Column(name = "requested_at", nullable = false, updatable = false)
    private Instant requestedAt;

    @Column(name = "active_at")
    private Instant activeAt;

    @Column(name = "cancelled_at")
    private Instant cancelledAt;

    /** Id is assigned by the domain, so tell Spring Data when to persist instead of merge. */
    @Transient
    private boolean isNew;

    protected HubJpaEntity() {
    }

    /** The airport snapshot of a new row. */
    record Airport(String iata, String name, String city, String countryCode, String countryName, String continent,
                   double latitude, double longitude, int runwayCategory, long annualPassengers, int trafficStars,
                   long taxPerFlight) {
    }

    static HubJpaEntity newRow(UUID hubId, UUID playerId, Airport airport, long price, boolean free,
                               UUID debitRequestId, Instant requestedAt) {
        HubJpaEntity e = new HubJpaEntity();
        e.hubId = hubId;
        e.playerId = playerId;
        e.iata = airport.iata();
        e.name = airport.name();
        e.city = airport.city();
        e.countryCode = airport.countryCode();
        e.countryName = airport.countryName();
        e.continent = airport.continent();
        e.latitude = airport.latitude();
        e.longitude = airport.longitude();
        e.runwayCategory = airport.runwayCategory();
        e.annualPassengers = airport.annualPassengers();
        e.trafficStars = airport.trafficStars();
        e.taxPerFlight = airport.taxPerFlight();
        e.price = price;
        e.free = free;
        e.debitRequestId = debitRequestId;
        e.requestedAt = requestedAt;
        e.isNew = true;
        return e;
    }

    /** The fields that change over a hub's life. */
    void apply(String status, String cancelReason, UUID refundRequestId, Instant activeAt, Instant cancelledAt) {
        this.status = status;
        this.cancelReason = cancelReason;
        this.refundRequestId = refundRequestId;
        this.activeAt = activeAt;
        this.cancelledAt = cancelledAt;
    }

    @PostLoad
    @PostPersist
    void markNotNew() {
        this.isNew = false;
    }

    @Override
    public UUID getId() { return hubId; }

    @Override
    public boolean isNew() { return isNew; }

    UUID getPlayerId() { return playerId; }
    Airport getAirport() {
        return new Airport(iata, name, city, countryCode, countryName, continent, latitude, longitude, runwayCategory,
                annualPassengers, trafficStars, taxPerFlight);
    }
    long getPrice() { return price; }
    boolean isFree() { return free; }
    UUID getDebitRequestId() { return debitRequestId; }
    UUID getRefundRequestId() { return refundRequestId; }
    String getStatus() { return status; }
    String getCancelReason() { return cancelReason; }
    Instant getRequestedAt() { return requestedAt; }
    Instant getActiveAt() { return activeAt; }
    Instant getCancelledAt() { return cancelledAt; }
}
