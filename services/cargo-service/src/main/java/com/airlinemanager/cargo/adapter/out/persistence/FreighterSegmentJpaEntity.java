package com.airlinemanager.cargo.adapter.out.persistence;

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

/** JPA mapping of a {@code freighter_segment}. Only {@code to_game} ever changes. */
@Entity
@Table(name = "freighter_segment")
class FreighterSegmentJpaEntity implements Persistable<UUID> {

    @Id
    @Column(name = "segment_id")
    private UUID segmentId;

    @Column(name = "aircraft_id", nullable = false)
    private UUID aircraftId;

    @Column(name = "route_id", nullable = false)
    private UUID routeId;

    @Column(name = "player_id", nullable = false)
    private UUID playerId;

    @Column(name = "cargo_tonnes", nullable = false)
    private int cargoTonnes;

    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(name = "departures", nullable = false)
    private int[] departures;

    @Column(name = "round_trip_minutes")
    private Integer roundTripMinutes;

    @Column(name = "from_game", nullable = false)
    private Instant fromGame;

    @Column(name = "to_game")
    private Instant toGame;

    @Transient
    private boolean isNew;

    protected FreighterSegmentJpaEntity() {
    }

    static FreighterSegmentJpaEntity newRow(UUID segmentId, UUID aircraftId, UUID routeId, UUID playerId,
                                            int cargoTonnes, int[] departures, Integer roundTripMinutes,
                                            Instant fromGame, Instant toGame) {
        FreighterSegmentJpaEntity e = new FreighterSegmentJpaEntity();
        e.segmentId = segmentId;
        e.aircraftId = aircraftId;
        e.routeId = routeId;
        e.playerId = playerId;
        e.cargoTonnes = cargoTonnes;
        e.departures = departures;
        e.roundTripMinutes = roundTripMinutes;
        e.fromGame = fromGame;
        e.toGame = toGame;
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
    int getCargoTonnes() { return cargoTonnes; }
    int[] getDepartures() { return departures; }
    Integer getRoundTripMinutes() { return roundTripMinutes; }
    Instant getFromGame() { return fromGame; }
    Instant getToGame() { return toGame; }
}
