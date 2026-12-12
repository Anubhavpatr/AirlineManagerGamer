package com.airlinemanager.operations.adapter.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

import java.util.UUID;

/** A row of {@code route_day_line}, owned by {@link DailyResultJpaEntity}. */
@Embeddable
class RouteDayLineEmbeddable {

    @Column(name = "route_id", nullable = false)
    private UUID routeId;

    @Column(name = "passengers", nullable = false)
    private long passengers;

    @Column(name = "revenue", nullable = false)
    private long revenue;

    @Column(name = "costs", nullable = false)
    private long costs;

    protected RouteDayLineEmbeddable() {
    }

    RouteDayLineEmbeddable(UUID routeId, long passengers, long revenue, long costs) {
        this.routeId = routeId;
        this.passengers = passengers;
        this.revenue = revenue;
        this.costs = costs;
    }

    UUID getRouteId() { return routeId; }
    long getPassengers() { return passengers; }
    long getRevenue() { return revenue; }
    long getCosts() { return costs; }
}
