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
import java.util.UUID;

/** JPA mapping of a {@code flown_aircraft} segment. Only {@code to_game} ever changes. */
@Entity
@Table(name = "flown_aircraft")
class FlownAircraftJpaEntity implements Persistable<UUID> {

    @Id
    @Column(name = "segment_id")
    private UUID segmentId;

    @Column(name = "aircraft_id", nullable = false)
    private UUID aircraftId;

    @Column(name = "route_id", nullable = false)
    private UUID routeId;

    @Column(name = "player_id", nullable = false)
    private UUID playerId;

    @Column(name = "economy_seats", nullable = false)
    private int economySeats;

    @Column(name = "business_seats", nullable = false)
    private int businessSeats;

    @Column(name = "first_seats", nullable = false)
    private int firstSeats;

    @Column(name = "cabin_units", nullable = false)
    private int cabinUnits;

    @Column(name = "cruise_kmh", nullable = false)
    private int cruiseKmh;

    @Column(name = "distance_km", nullable = false)
    private long distanceKm;

    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(name = "departures", nullable = false)
    private int[] departures;

    @Column(name = "from_game", nullable = false)
    private Instant fromGame;

    @Column(name = "to_game")
    private Instant toGame;

    /** Round 9 (V3): game minutes of one rotation; null for rows and events from before. */
    @Column(name = "round_trip_minutes")
    private Integer roundTripMinutes;

    @Transient
    private boolean isNew;

    protected FlownAircraftJpaEntity() {
    }

    static FlownAircraftJpaEntity newRow(UUID segmentId, UUID aircraftId, UUID routeId, UUID playerId, int economy,
                                         int business, int first, int cabinUnits, int cruiseKmh, long distanceKm,
                                         int[] departures, Instant fromGame, Instant toGame,
                                         Integer roundTripMinutes) {
        FlownAircraftJpaEntity e = new FlownAircraftJpaEntity();
        e.segmentId = segmentId;
        e.aircraftId = aircraftId;
        e.routeId = routeId;
        e.playerId = playerId;
        e.economySeats = economy;
        e.businessSeats = business;
        e.firstSeats = first;
        e.cabinUnits = cabinUnits;
        e.cruiseKmh = cruiseKmh;
        e.distanceKm = distanceKm;
        e.departures = departures;
        e.fromGame = fromGame;
        e.toGame = toGame;
        e.roundTripMinutes = roundTripMinutes;
        e.isNew = true;
        return e;
    }

    void closeAt(Instant toGame) {
        this.toGame = toGame;
    }

    @Override
    public UUID getId() { return segmentId; }

    @Override
    public boolean isNew() { return isNew; }

    UUID getAircraftId() { return aircraftId; }
    UUID getRouteId() { return routeId; }
    UUID getPlayerId() { return playerId; }
    int getEconomySeats() { return economySeats; }
    int getBusinessSeats() { return businessSeats; }
    int getFirstSeats() { return firstSeats; }
    int getCabinUnits() { return cabinUnits; }
    int getCruiseKmh() { return cruiseKmh; }
    long getDistanceKm() { return distanceKm; }
    int[] getDepartures() { return departures; }
    Instant getFromGame() { return fromGame; }
    Instant getToGame() { return toGame; }
    Integer getRoundTripMinutes() { return roundTripMinutes; }
}
