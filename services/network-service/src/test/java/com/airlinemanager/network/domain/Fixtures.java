package com.airlinemanager.network.domain;

import com.airlinemanager.network.domain.model.AirportRef;
import com.airlinemanager.network.domain.model.Coordinates;
import com.airlinemanager.network.domain.model.Iata;
import com.airlinemanager.network.domain.model.PlayerId;
import com.airlinemanager.network.domain.model.PricingRule;
import com.airlinemanager.network.domain.model.RequestId;
import com.airlinemanager.network.domain.model.Route;
import com.airlinemanager.network.domain.model.RouteId;

import java.time.Instant;
import java.util.UUID;

/** Shared test data: real coordinates of three seeded airports (world-service V2). */
public final class Fixtures {

    public static final AirportRef DXB = new AirportRef(new Iata("DXB"), new Coordinates(25.2528, 55.3644));
    public static final AirportRef LHR = new AirportRef(new Iata("LHR"), new Coordinates(51.4700, -0.4543));
    public static final AirportRef JFK = new AirportRef(new Iata("JFK"), new Coordinates(40.6413, -73.7781));
    public static final PricingRule PRICING = new PricingRule(50_000, 100);
    public static final Instant T0 = Instant.parse("2026-12-11T10:00:00Z");

    private Fixtures() {
    }

    public static PlayerId player() {
        return new PlayerId(UUID.randomUUID());
    }

    /** A new DXB → LHR route, events already pulled. */
    public static Route pendingRoute(PlayerId player, RequestId debitRequestId) {
        Route route = Route.request(RouteId.newId(), player, DXB, LHR, PRICING, debitRequestId, T0);
        route.pullDomainEvents();
        return route;
    }
}
