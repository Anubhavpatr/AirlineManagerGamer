package com.airlinemanager.network.adapter.out.persistence;

import com.airlinemanager.network.application.port.out.HubRouteStats;
import com.airlinemanager.network.application.port.out.RouteRepository;
import com.airlinemanager.network.domain.exception.RouteAlreadyExistsException;
import com.airlinemanager.network.domain.model.AirportPair;
import com.airlinemanager.network.domain.model.AirportRef;
import com.airlinemanager.network.domain.model.CancelReason;
import com.airlinemanager.network.domain.model.Coordinates;
import com.airlinemanager.network.domain.model.HubId;
import com.airlinemanager.network.domain.model.Iata;
import com.airlinemanager.network.domain.model.MarketSize;
import com.airlinemanager.network.domain.model.Money;
import com.airlinemanager.network.domain.model.PlayerId;
import com.airlinemanager.network.domain.model.RequestId;
import com.airlinemanager.network.domain.model.Route;
import com.airlinemanager.network.domain.model.RouteId;
import com.airlinemanager.network.domain.model.RouteMarketSizes;
import com.airlinemanager.network.domain.model.RouteStatus;
import com.airlinemanager.outbox.AdvisoryLocks;
import jakarta.persistence.EntityManager;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Repository
class RoutePersistenceAdapter implements RouteRepository {

    static final String PAIR_LOCK_NAMESPACE = "network.route.pair";
    static final String OPEN_PAIR_INDEX = "ux_route_open_pair";
    private static final List<String> BLOCKING_STATUSES = Arrays.stream(RouteStatus.values())
            .filter(RouteStatus::blocksPair).map(Enum::name).toList();
    private static final List<String> HUB_DISCOUNT_STATUSES = Arrays.stream(RouteStatus.values())
            .filter(RouteStatus::countsTowardsHubDiscount).map(Enum::name).toList();

    private final RouteSpringDataRepository repository;
    private final EntityManager entityManager;

    RoutePersistenceAdapter(RouteSpringDataRepository repository, EntityManager entityManager) {
        this.repository = repository;
        this.entityManager = entityManager;
    }

    @Override
    public void lockPair(PlayerId playerId, AirportPair pair) {
        AdvisoryLocks.lockForTransaction(entityManager,
                AdvisoryLocks.key(PAIR_LOCK_NAMESPACE, playerId + ":" + pair.key()));
    }

    @Override
    public boolean existsPendingOrActive(PlayerId playerId, AirportPair pair) {
        return repository.existsByPlayerIdAndPairFirstAndPairSecondAndStatusIn(playerId.value(),
                pair.first().code(), pair.second().code(), BLOCKING_STATUSES);
    }

    @Override
    public int countOpenedAtHub(HubId hubId) {
        return Math.toIntExact(repository.countByHubIdAndStatusIn(hubId.value(), HUB_DISCOUNT_STATUSES));
    }

    @Override
    public Map<HubId, HubRouteStats> activeRouteStatsByHub(PlayerId playerId) {
        Map<HubId, HubRouteStats> stats = new HashMap<>();
        for (Object[] row : repository.statsByHub(playerId.value(), RouteStatus.ACTIVE.name())) {
            stats.put(new HubId((UUID) row[0]),
                    new HubRouteStats(Math.toIntExact(((Number) row[1]).longValue()), ((Number) row[2]).longValue()));
        }
        return stats;
    }

    @Override
    public Optional<Route> findById(RouteId id) {
        return repository.findById(id.value()).map(RoutePersistenceAdapter::toDomain);
    }

    @Override
    public Optional<Route> findByIdForUpdate(RouteId id) {
        return repository.findByIdForUpdate(id.value()).map(RoutePersistenceAdapter::toDomain);
    }

    @Override
    public Optional<Route> findByDebitRequestIdForUpdate(RequestId requestId) {
        return repository.findByDebitRequestIdForUpdate(requestId.value()).map(RoutePersistenceAdapter::toDomain);
    }

    @Override
    public List<Route> findByPlayer(PlayerId playerId) {
        return repository.findByPlayerIdOrderByRequestedAtDescRouteIdAsc(playerId.value()).stream()
                .map(RoutePersistenceAdapter::toDomain).toList();
    }

    @Override
    public List<Route> findOverdueForUpdateSkipLocked(Instant cutoff, int limit) {
        return repository.findOverdueForUpdateSkipLocked(cutoff, limit).stream().map(RoutePersistenceAdapter::toDomain).toList();
    }

    @Override
    public List<RouteId> findPendingRequestedAtOrBefore(Instant cutoff, int limit) {
        return repository.findIdsByStatusRequestedAtOrBefore(RouteStatus.PENDING_PAYMENT.name(), cutoff,
                PageRequest.of(0, limit)).stream().map(RouteId::new).toList();
    }

    /**
     * Updates the managed row when the route was loaded in this transaction (no extra query);
     * otherwise inserts a new row. Flushes so a unique-index violation surfaces here.
     */
    @Override
    public Route save(Route route) {
        RouteJpaEntity entity = repository.findById(route.id().value()).orElseGet(() -> newRow(route));
        entity.apply(route.status().name(),
                route.cancelReason().map(CancelReason::code).orElse(null),
                route.refundRequestId().map(RequestId::value).orElse(null),
                route.openedAt().orElse(null),
                route.cancelledAt().orElse(null),
                route.closedAt().orElse(null));
        try {
            return toDomain(repository.saveAndFlush(entity));
        } catch (DataIntegrityViolationException e) {
            if (mentions(e, OPEN_PAIR_INDEX)) {
                throw new RouteAlreadyExistsException(route.pair());
            }
            throw e;
        }
    }

    private static RouteJpaEntity newRow(Route route) {
        AirportPair pair = route.pair();
        return RouteJpaEntity.newRow(route.id().value(), route.playerId().value(),
                route.hubId().map(HubId::value).orElse(null), route.origin().iata().code(), route.origin().location().latitude(),
                route.origin().location().longitude(),
                route.destination().iata().code(), route.destination().location().latitude(),
                route.destination().location().longitude(),
                pair.first().code(), pair.second().code(), route.distanceKm(), route.openingCost().amount(),
                route.grossCost().amount(), route.discountPercent(),
                route.marketSizes().fromSize().map(MarketSize::value).orElse(null),
                route.marketSizes().toSize().map(MarketSize::value).orElse(null),
                route.debitRequestId().value(), route.requestedAt());
    }

    private static boolean mentions(Throwable e, String text) {
        for (Throwable t = e; t != null; t = t.getCause()) {
            if (t.getMessage() != null && t.getMessage().contains(text)) {
                return true;
            }
        }
        return false;
    }

    private static Route toDomain(RouteJpaEntity e) {
        UUID refund = e.getRefundRequestId();
        return Route.restore(
                new RouteId(e.getId()),
                new PlayerId(e.getPlayerId()),
                e.getHubId() == null ? null : new HubId(e.getHubId()),
                new AirportRef(new Iata(e.getOriginIata()), new Coordinates(e.getOriginLat(), e.getOriginLon())),
                new AirportRef(new Iata(e.getDestinationIata()),
                        new Coordinates(e.getDestinationLat(), e.getDestinationLon())),
                e.getDistanceKm(),
                Money.cash(e.getOpeningCost()),
                Money.cash(e.getGrossCost() == null ? e.getOpeningCost() : e.getGrossCost()),
                e.getDiscountPercent() == null ? 0 : e.getDiscountPercent(),
                new RequestId(e.getDebitRequestId()),
                RouteStatus.valueOf(e.getStatus()),
                e.getCancelReason() == null ? null : new CancelReason(e.getCancelReason()),
                refund == null ? null : new RequestId(refund),
                e.getRequestedAt(),
                e.getOpenedAt(),
                e.getCancelledAt(),
                e.getClosedAt(),
                new RouteMarketSizes(MarketSize.ofNullable(e.getFromMarketSize()),
                        MarketSize.ofNullable(e.getToMarketSize())));
    }
}
