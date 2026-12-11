package com.airlinemanager.homeview.application;

import com.airlinemanager.homeview.application.port.out.HomeRouteRepository;
import com.airlinemanager.homeview.domain.model.HomeRoute;
import com.airlinemanager.homeview.domain.model.PlayerId;
import com.airlinemanager.homeview.domain.model.RouteId;
import com.airlinemanager.homeview.domain.model.RouteProjection;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * In-memory {@link HomeRouteRepository} for application tests without Spring. Stores state copies,
 * like the database, so a test sees only what was saved.
 */
public class InMemoryHomeRouteRepository implements HomeRouteRepository {

    public final Map<RouteId, RouteProjection> routes = new LinkedHashMap<>();
    public final List<RouteId> locks = new ArrayList<>();
    public int saves;

    @Override
    public Optional<RouteProjection> findById(RouteId routeId) {
        return Optional.ofNullable(routes.get(routeId)).map(InMemoryHomeRouteRepository::copy);
    }

    @Override
    public void lockForProjection(RouteId routeId) {
        locks.add(routeId);
    }

    @Override
    public void save(RouteProjection projection) {
        saves++;
        routes.put(projection.routeId(), copy(projection));
    }

    @Override
    public List<HomeRoute> findOpenByPlayer(PlayerId playerId) {
        return routes.values().stream()
                .flatMap(p -> p.route().stream())
                .filter(r -> r.playerId().equals(playerId))
                .sorted(Comparator.comparing((HomeRoute r) -> r.from().code())
                        .thenComparing(r -> r.to().code())
                        .thenComparing(r -> r.id().value()))
                .toList();
    }

    private static RouteProjection copy(RouteProjection p) {
        return switch (p.state()) {
            case OPEN -> RouteProjection.restoreOpen(p.route().orElseThrow(), p.eventAt().orElseThrow());
            case CLOSED -> RouteProjection.restoreClosed(p.routeId(), p.playerId().orElseThrow(), p.eventAt().orElseThrow());
            case UNKNOWN -> throw new IllegalStateException("An unknown route is never saved");
        };
    }
}
