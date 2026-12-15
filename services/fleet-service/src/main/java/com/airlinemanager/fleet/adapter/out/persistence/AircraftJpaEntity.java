package com.airlinemanager.fleet.adapter.out.persistence;

import jakarta.persistence.CascadeType;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import org.springframework.data.domain.Persistable;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * JPA mapping of {@code aircraft} with its money requests (cascade, one repository per aggregate)
 * and its scheduled departures.
 * No {@code @Version}: locking is pessimistic (ADR 0001).
 */
@Entity
@Table(name = "aircraft")
class AircraftJpaEntity implements Persistable<UUID> {

    @Id
    @Column(name = "aircraft_id")
    private UUID aircraftId;

    @Column(name = "player_id", nullable = false, updatable = false)
    private UUID playerId;

    @Column(name = "model_id", nullable = false, length = 10, updatable = false)
    private String modelId;

    @Column(name = "model_name", nullable = false, length = 100, updatable = false)
    private String modelName;

    @Column(name = "range_km", nullable = false, updatable = false)
    private int rangeKm;

    @Column(name = "cruise_kmh", nullable = false, updatable = false)
    private int cruiseKmh;

    @Column(name = "category", nullable = false, updatable = false)
    private short category;

    @Column(name = "cabin_units", nullable = false, updatable = false)
    private int cabinUnits;

    /** Round 13 (V9): above 0 for a freighter. */
    @Column(name = "cargo_tonnes", nullable = false, updatable = false)
    private int cargoTonnes;

    @Column(name = "max_business", nullable = false, updatable = false)
    private int maxBusiness;

    @Column(name = "max_first", nullable = false, updatable = false)
    private int maxFirst;

    @Column(name = "registration", nullable = false, length = 7, updatable = false)
    private String registration;

    @Column(name = "price", nullable = false, updatable = false)
    private long price;

    @Column(name = "economy_seats", nullable = false)
    private int economySeats;

    @Column(name = "business_seats", nullable = false)
    private int businessSeats;

    @Column(name = "first_seats", nullable = false)
    private int firstSeats;

    @Column(name = "status", nullable = false, length = 20)
    private String status;

    @Column(name = "cancel_reason", length = 100)
    private String cancelReason;

    @Column(name = "route_id")
    private UUID routeId;

    @Column(name = "weekly_rotations")
    private Integer weeklyRotations;

    @Column(name = "round_trip_minutes")
    private Long roundTripMinutes;

    @Column(name = "banked_flown_minutes", nullable = false)
    private long bankedFlownMinutes;

    @Column(name = "segment_started_at", nullable = false)
    private Instant segmentStartedAt;

    @Column(name = "age_started_at", nullable = false)
    private Instant ageStartedAt;

    @Column(name = "last_check_at")
    private Instant lastCheckAt;

    @Column(name = "ordered_at", nullable = false, updatable = false)
    private Instant orderedAt;

    @Column(name = "delivered_at")
    private Instant deliveredAt;

    /** Set while {@code IN_DELIVERY} (ADR 0020). */
    @Column(name = "delivery_due_at")
    private Instant deliveryDueAt;

    /** Set once {@code SOLD} (ADR 0020). */
    @Column(name = "sold_at")
    private Instant soldAt;

    @OneToMany(cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    @JoinColumn(name = "aircraft_id", nullable = false, updatable = false)
    @OrderBy("requestedAt ASC")
    private List<MoneyRequestJpaEntity> requests = new ArrayList<>();

    /**
     * The weekly calendar ({@code scheduled_departure}, ADR 0021): minutes of the week, empty when
     * unassigned. Written only with the aircraft, under its row lock.
     */
    @ElementCollection(fetch = FetchType.LAZY)
    @CollectionTable(name = "scheduled_departure", joinColumns = @JoinColumn(name = "aircraft_id"))
    @Column(name = "minute_of_week", nullable = false)
    private Set<Integer> departures = new HashSet<>();

    /** Id is assigned by the domain, so tell Spring Data when to persist instead of merge. */
    @Transient
    private boolean isNew;

    protected AircraftJpaEntity() {
    }

    static AircraftJpaEntity newRow(UUID aircraftId, UUID playerId, String modelId, String modelName, int rangeKm,
                                    int cruiseKmh, short category, int cabinUnits, int maxBusiness, int maxFirst,
                                    int cargoTonnes, String registration, long price, Instant orderedAt) {
        AircraftJpaEntity e = new AircraftJpaEntity();
        e.aircraftId = aircraftId;
        e.playerId = playerId;
        e.modelId = modelId;
        e.modelName = modelName;
        e.rangeKm = rangeKm;
        e.cruiseKmh = cruiseKmh;
        e.category = category;
        e.cabinUnits = cabinUnits;
        e.maxBusiness = maxBusiness;
        e.maxFirst = maxFirst;
        e.cargoTonnes = cargoTonnes;
        e.registration = registration;
        e.price = price;
        e.orderedAt = orderedAt;
        e.isNew = true;
        return e;
    }

    /** The fields that change over an aircraft's life. */
    void apply(int economySeats, int businessSeats, int firstSeats, String status, String cancelReason, UUID routeId,
               Integer weeklyRotations, Long roundTripMinutes, long bankedFlownMinutes, Instant segmentStartedAt,
               Instant ageStartedAt, Instant lastCheckAt, Instant deliveredAt, Instant deliveryDueAt,
               Instant soldAt) {
        this.economySeats = economySeats;
        this.businessSeats = businessSeats;
        this.firstSeats = firstSeats;
        this.status = status;
        this.cancelReason = cancelReason;
        this.routeId = routeId;
        this.weeklyRotations = weeklyRotations;
        this.roundTripMinutes = roundTripMinutes;
        this.bankedFlownMinutes = bankedFlownMinutes;
        this.segmentStartedAt = segmentStartedAt;
        this.ageStartedAt = ageStartedAt;
        this.lastCheckAt = lastCheckAt;
        this.deliveredAt = deliveredAt;
        this.deliveryDueAt = deliveryDueAt;
        this.soldAt = soldAt;
    }

    @PostLoad
    @PostPersist
    void markNotNew() {
        this.isNew = false;
    }

    @Override
    public UUID getId() { return aircraftId; }

    @Override
    public boolean isNew() { return isNew; }

    UUID getPlayerId() { return playerId; }
    String getModelId() { return modelId; }
    String getModelName() { return modelName; }
    int getRangeKm() { return rangeKm; }
    int getCruiseKmh() { return cruiseKmh; }
    short getCategory() { return category; }
    int getCabinUnits() { return cabinUnits; }
    int getCargoTonnes() { return cargoTonnes; }
    int getMaxBusiness() { return maxBusiness; }
    int getMaxFirst() { return maxFirst; }
    String getRegistration() { return registration; }
    long getPrice() { return price; }
    int getEconomySeats() { return economySeats; }
    int getBusinessSeats() { return businessSeats; }
    int getFirstSeats() { return firstSeats; }
    String getStatus() { return status; }
    String getCancelReason() { return cancelReason; }
    UUID getRouteId() { return routeId; }
    Integer getWeeklyRotations() { return weeklyRotations; }
    Long getRoundTripMinutes() { return roundTripMinutes; }
    long getBankedFlownMinutes() { return bankedFlownMinutes; }
    Instant getSegmentStartedAt() { return segmentStartedAt; }
    Instant getAgeStartedAt() { return ageStartedAt; }
    Instant getLastCheckAt() { return lastCheckAt; }
    Instant getOrderedAt() { return orderedAt; }
    Instant getDeliveredAt() { return deliveredAt; }
    Instant getDeliveryDueAt() { return deliveryDueAt; }
    Instant getSoldAt() { return soldAt; }
    List<MoneyRequestJpaEntity> getRequests() { return requests; }
    Set<Integer> getDepartures() { return departures; }
}
