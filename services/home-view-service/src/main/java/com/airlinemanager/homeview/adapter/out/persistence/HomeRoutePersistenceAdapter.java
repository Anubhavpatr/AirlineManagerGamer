package com.airlinemanager.homeview.adapter.out.persistence;

import com.airlinemanager.homeview.application.port.out.HomeRouteRepository;
import com.airlinemanager.homeview.domain.model.Coordinates;
import com.airlinemanager.homeview.domain.model.HomeRoute;
import com.airlinemanager.homeview.domain.model.Iata;
import com.airlinemanager.homeview.domain.model.PlayerId;
import com.airlinemanager.homeview.domain.model.RouteId;
import com.airlinemanager.homeview.domain.model.RouteProjection;
import com.airlinemanager.outbox.AdvisoryLocks;
import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Open routes in {@code home_route}, closed ones as tombstones in {@code home_route_closed}. */
@Repository
class HomeRoutePersistenceAdapter implements HomeRouteRepository {

    static final String PROJECTION_LOCK_NAMESPACE = "home.route";

    private final HomeRouteSpringDataRepository openRoutes;
    private final ClosedRouteSpringDataRepository closedRoutes;
    private final EntityManager entityManager;

    HomeRoutePersistenceAdapter(HomeRouteSpringDataRepository openRoutes, ClosedRouteSpringDataRepository closedRoutes,
                                EntityManager entityManager) {
        this.openRoutes = openRoutes;
        this.closedRoutes = closedRoutes;
        this.entityManager = entityManager;
    }

    @Override
    public Optional<RouteProjection> findById(RouteId routeId) {
        Optional<RouteProjection> closed = closedRoutes.findById(routeId.value())
                .map(e -> RouteProjection.restoreClosed(routeId, new PlayerId(e.getPlayerId()), e.getEventAt()));
        if (closed.isPresent()) {
            return closed;
        }
        return openRoutes.findById(routeId.value())
                .map(e -> RouteProjection.restoreOpen(toDomain(e), e.getEventAt()));
    }

    @Override
    public void lockForProjection(RouteId routeId) {
        AdvisoryLocks.lockForTransaction(entityManager,
                AdvisoryLocks.key(PROJECTION_LOCK_NAMESPACE, routeId.toString()));
    }

    @Override
    public void save(RouteProjection projection) {
        UUID id = projection.routeId().value();
        switch (projection.state()) {
            case OPEN -> {
                HomeRoute r = projection.route().orElseThrow();
                HomeRouteJpaEntity entity = openRoutes.findById(id).orElseGet(() -> HomeRouteJpaEntity.newRow(id));
                entity.apply(r.playerId().value(), r.from().code(), r.to().code(),
                        r.fromPosition().lat(), r.fromPosition().lon(), r.toPosition().lat(), r.toPosition().lon(),
                        projection.eventAt().orElseThrow());
                openRoutes.saveAndFlush(entity);
            }
            case CLOSED -> {
                openRoutes.findById(id).ifPresent(openRoutes::delete);
                ClosedRouteJpaEntity tombstone = closedRoutes.findById(id)
                        .orElseGet(() -> ClosedRouteJpaEntity.newRow(id));
                tombstone.apply(projection.playerId().orElseThrow().value(), projection.eventAt().orElseThrow());
                closedRoutes.saveAndFlush(tombstone);
            }
            case UNKNOWN -> throw new IllegalStateException("Nothing to save for unknown route " + id);
        }
    }

    @Override
    public List<HomeRoute> findOpenByPlayer(PlayerId playerId) {
        return openRoutes.findByPlayerIdOrderByFromIataAscToIataAscRouteIdAsc(playerId.value()).stream()
                .map(HomeRoutePersistenceAdapter::toDomain)
                .toList();
    }

    private static HomeRoute toDomain(HomeRouteJpaEntity e) {
        return new HomeRoute(new RouteId(e.getId()), new PlayerId(e.getPlayerId()),
                new Iata(e.getFromIata()), new Iata(e.getToIata()),
                new Coordinates(e.getFromLat(), e.getFromLon()), new Coordinates(e.getToLat(), e.getToLon()));
    }
}
