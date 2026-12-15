package com.airlinemanager.cargo.adapter.out.persistence;

import com.airlinemanager.cargo.application.port.out.CargoMarketRepository;
import com.airlinemanager.cargo.domain.model.CargoMarket;
import com.airlinemanager.cargo.domain.model.CargoTerms;
import com.airlinemanager.cargo.domain.model.Iata;
import com.airlinemanager.cargo.domain.model.MarketSize;
import com.airlinemanager.cargo.domain.model.MarketStatus;
import com.airlinemanager.cargo.domain.model.PlayerId;
import com.airlinemanager.cargo.domain.model.RatePeriod;
import com.airlinemanager.cargo.domain.model.RouteId;
import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Repository;

import java.time.Clock;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Maps {@link CargoMarket} to {@code cargo_route} and {@code cargo_rate_history}. Lock site (ADR 0019): the route row,
 * by {@code INSERT … ON CONFLICT DO NOTHING} or {@code PESSIMISTIC_WRITE}; rate rows are written only under it.
 */
@Repository
class CargoMarketPersistenceAdapter implements CargoMarketRepository {

    private final CargoRouteSpringDataRepository routes;
    private final CargoRatePeriodSpringDataRepository rates;
    private final EntityManager entityManager;
    private final Clock clock;

    CargoMarketPersistenceAdapter(CargoRouteSpringDataRepository routes, CargoRatePeriodSpringDataRepository rates,
                                  EntityManager entityManager, Clock clock) {
        this.routes = routes;
        this.rates = rates;
        this.entityManager = entityManager;
        this.clock = clock;
    }

    @Override
    public boolean insertIfAbsent(CargoMarket m) {
        CargoTerms t = m.terms();
        int inserted = routes.insertIfAbsent(m.routeId().value(), m.playerId().value(), iata(m.from()), iata(m.to()),
                t.distanceKm(), t.fromSize().value(), t.toSize().value(), m.status().name(), clock.instant());
        if (inserted == 0) {
            return false;
        }
        insertNewPeriods(m);
        return true;
    }

    @Override
    public Optional<CargoMarket> findByIdForUpdate(RouteId routeId) {
        return routes.findForUpdate(routeId.value()).map(r -> toDomain(List.of(r)).get(0));
    }

    @Override
    public void save(CargoMarket m) {
        CargoRouteJpaEntity row = routes.findById(m.routeId().value())
                .orElseThrow(() -> new IllegalStateException("No cargo_route " + m.routeId()));
        row.apply(m.status().name(), m.rateChangedAt().orElse(null), clock.instant());
        insertNewPeriods(m);
    }

    @Override
    public List<CargoMarket> findOpenByPlayer(PlayerId playerId) {
        return toDomain(routes.findOpenByPlayer(playerId.value()));
    }

    @Override
    public List<CargoMarket> findByIds(Collection<RouteId> routeIds) {
        return toDomain(routes.findAllById(routeIds.stream().map(RouteId::value).toList()));
    }

    /** The history only grows: rows already stored are never written again. */
    private void insertNewPeriods(CargoMarket m) {
        for (RatePeriod p : m.history()) {
            CargoRatePeriodJpaEntity.Key key = new CargoRatePeriodJpaEntity.Key(m.routeId().value(),
                    p.effectiveFrom());
            if (entityManager.find(CargoRatePeriodJpaEntity.class, key) == null) {
                entityManager.persist(new CargoRatePeriodJpaEntity(m.routeId().value(), p.effectiveFrom(), p.rate()));
            }
        }
        entityManager.flush();
    }

    private List<CargoMarket> toDomain(List<CargoRouteJpaEntity> rows) {
        if (rows.isEmpty()) {
            return List.of();
        }
        Map<UUID, List<RatePeriod>> history = rates
                .findByRouteIdIn(rows.stream().map(CargoRouteJpaEntity::getRouteId).toList()).stream()
                .collect(Collectors.groupingBy(CargoRatePeriodJpaEntity::getRouteId,
                        Collectors.mapping(p -> new RatePeriod(p.getEffectiveFrom(), p.getRate()),
                                Collectors.toList())));
        return rows.stream().map(r -> toDomain(r, history.getOrDefault(r.getRouteId(), List.of()))).toList();
    }

    private static CargoMarket toDomain(CargoRouteJpaEntity r, List<RatePeriod> history) {
        return CargoMarket.restore(new RouteId(r.getRouteId()), new PlayerId(r.getPlayerId()),
                r.getFromIata() == null ? null : Iata.parse(r.getFromIata()),
                r.getToIata() == null ? null : Iata.parse(r.getToIata()),
                new CargoTerms(r.getDistanceKm(), new MarketSize(r.getFromMarketSize()),
                        new MarketSize(r.getToMarketSize())),
                r.getRateChangedAt(), MarketStatus.valueOf(r.getStatus()), history);
    }

    private static String iata(Iata iata) {
        return iata == null ? null : iata.toString();
    }
}
