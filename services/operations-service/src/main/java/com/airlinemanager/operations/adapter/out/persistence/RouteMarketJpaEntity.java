package com.airlinemanager.operations.adapter.out.persistence;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import org.springframework.data.domain.Persistable;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** JPA mapping of {@code route_market} with its {@code fares_history} rows. No {@code @Version} (ADR 0001). */
@Entity
@Table(name = "route_market")
class RouteMarketJpaEntity implements Persistable<UUID> {

    @Id
    @Column(name = "route_id")
    private UUID routeId;

    @Column(name = "player_id", nullable = false)
    private UUID playerId;

    @Column(name = "hub_id")
    private UUID hubId;

    @Column(name = "from_iata")
    private String fromIata;

    @Column(name = "to_iata")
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

    @Column(name = "opened_at_game")
    private Instant openedAtGame;

    @Column(name = "fares_changed_at")
    private Instant faresChangedAt;

    @Column(name = "status", nullable = false)
    private String status;

    @Column(name = "closed_at_game")
    private Instant closedAtGame;

    @ElementCollection(fetch = FetchType.LAZY)
    @CollectionTable(name = "fares_history", joinColumns = @JoinColumn(name = "route_id"))
    private List<FarePeriodEmbeddable> history = new ArrayList<>();

    @Transient
    private boolean isNew;

    protected RouteMarketJpaEntity() {
    }

    static RouteMarketJpaEntity newRow(UUID routeId, UUID playerId, UUID hubId, String fromIata, String toIata,
                                       long distanceKm, int fromSize, int toSize, Instant openedAtGame) {
        RouteMarketJpaEntity e = new RouteMarketJpaEntity();
        e.routeId = routeId;
        e.playerId = playerId;
        e.hubId = hubId;
        e.fromIata = fromIata;
        e.toIata = toIata;
        e.distanceKm = distanceKm;
        e.fromSize = (short) fromSize;
        e.toSize = (short) toSize;
        e.openedAtGame = openedAtGame;
        e.isNew = true;
        return e;
    }

    void apply(Long economy, Long business, Long first, Instant faresChangedAt, String status, Instant closedAtGame,
               List<FarePeriodEmbeddable> history) {
        this.economyFare = economy;
        this.businessFare = business;
        this.firstFare = first;
        this.faresChangedAt = faresChangedAt;
        this.status = status;
        this.closedAtGame = closedAtGame;
        this.history.clear();
        this.history.addAll(history);
    }

    @Override
    public UUID getId() { return routeId; }

    @Override
    public boolean isNew() { return isNew; }

    UUID getPlayerId() { return playerId; }
    UUID getHubId() { return hubId; }
    String getFromIata() { return fromIata; }
    String getToIata() { return toIata; }
    long getDistanceKm() { return distanceKm; }
    int getFromSize() { return fromSize; }
    int getToSize() { return toSize; }
    Long getEconomyFare() { return economyFare; }
    Long getBusinessFare() { return businessFare; }
    Long getFirstFare() { return firstFare; }
    Instant getOpenedAtGame() { return openedAtGame; }
    Instant getFaresChangedAt() { return faresChangedAt; }
    String getStatus() { return status; }
    Instant getClosedAtGame() { return closedAtGame; }
    List<FarePeriodEmbeddable> getHistory() { return history; }
}
