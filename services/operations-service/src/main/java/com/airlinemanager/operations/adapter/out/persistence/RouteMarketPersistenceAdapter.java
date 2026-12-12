package com.airlinemanager.operations.adapter.out.persistence;

import com.airlinemanager.operations.application.port.out.RouteMarketRepository;
import com.airlinemanager.operations.domain.model.FarePeriod;
import com.airlinemanager.operations.domain.model.Fares;
import com.airlinemanager.operations.domain.model.HubId;
import com.airlinemanager.operations.domain.model.Iata;
import com.airlinemanager.operations.domain.model.MarketSize;
import com.airlinemanager.operations.domain.model.MarketStatus;
import com.airlinemanager.operations.domain.model.MarketTerms;
import com.airlinemanager.operations.domain.model.PlayerId;
import com.airlinemanager.operations.domain.model.RouteId;
import com.airlinemanager.operations.domain.model.RouteMarket;
import com.airlinemanager.outbox.AdvisoryLocks;
import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Repository
class RouteMarketPersistenceAdapter implements RouteMarketRepository {

    static final String LOCK_NAMESPACE = "operations.route_market";

    private final RouteMarketSpringDataRepository repository;
    private final EntityManager entityManager;

    RouteMarketPersistenceAdapter(RouteMarketSpringDataRepository repository, EntityManager entityManager) {
        this.repository = repository;
        this.entityManager = entityManager;
    }

    @Override
    public void lockForReplication(RouteId routeId) {
        AdvisoryLocks.lockForTransaction(entityManager, AdvisoryLocks.key(LOCK_NAMESPACE, routeId.toString()));
    }

    @Override
    public Optional<RouteMarket> findById(RouteId routeId) {
        return repository.findById(routeId.value()).map(RouteMarketPersistenceAdapter::toDomain);
    }

    @Override
    public Optional<RouteMarket> findByIdForUpdate(RouteId routeId) {
        return repository.findByIdForUpdate(routeId.value()).map(RouteMarketPersistenceAdapter::toDomain);
    }

    @Override
    public Map<RouteId, RouteMarket> findByIds(Collection<RouteId> routeIds) {
        Map<RouteId, RouteMarket> found = new LinkedHashMap<>();
        if (routeIds.isEmpty()) {
            return found;
        }
        repository.findAllById(routeIds.stream().map(RouteId::value).toList())
                .forEach(e -> found.put(new RouteId(e.getId()), toDomain(e)));
        return found;
    }

    @Override
    public List<RouteMarket> findOpenByPlayer(PlayerId playerId) {
        return repository.findByPlayerIdAndStatusOrderByOpenedAtGameAscRouteIdAsc(playerId.value(),
                MarketStatus.OPEN.name()).stream().map(RouteMarketPersistenceAdapter::toDomain).toList();
    }

    @Override
    public void save(RouteMarket market) {
        RouteMarketJpaEntity entity = repository.findById(market.routeId().value()).orElseGet(() ->
                RouteMarketJpaEntity.newRow(market.routeId().value(), market.playerId().value(),
                        market.hubId().map(HubId::value).orElse(null),
                        market.from() == null ? null : market.from().code(),
                        market.to() == null ? null : market.to().code(), market.terms().distanceKm(),
                        market.terms().fromSize().value(), market.terms().toSize().value(), market.openedAtGame()));
        Fares fares = market.fares();
        entity.apply(fares == null ? null : fares.economy(), fares == null ? null : fares.business(),
                fares == null ? null : fares.first(), market.faresChangedAt().orElse(null), market.status().name(),
                market.closedAtGame().orElse(null),
                market.history().stream().map(p -> new FarePeriodEmbeddable(p.effectiveFrom(), p.fares().economy(),
                        p.fares().business(), p.fares().first())).toList());
        repository.saveAndFlush(entity);
    }

    private static RouteMarket toDomain(RouteMarketJpaEntity e) {
        Fares fares = e.getEconomyFare() == null ? null
                : new Fares(e.getEconomyFare(), e.getBusinessFare(), e.getFirstFare());
        List<FarePeriod> history = e.getHistory().stream()
                .map(p -> new FarePeriod(p.getEffectiveFrom(), new Fares(p.getEconomy(), p.getBusiness(), p.getFirst())))
                .toList();
        return RouteMarket.restore(new RouteId(e.getId()), new PlayerId(e.getPlayerId()),
                e.getHubId() == null ? null : new HubId(e.getHubId()),
                e.getFromIata() == null ? null : new Iata(e.getFromIata()),
                e.getToIata() == null ? null : new Iata(e.getToIata()),
                new MarketTerms(e.getDistanceKm(), new MarketSize(e.getFromSize()), new MarketSize(e.getToSize())),
                e.getOpenedAtGame(), fares, e.getFaresChangedAt(), MarketStatus.valueOf(e.getStatus()),
                e.getClosedAtGame(), history);
    }
}
