package com.airlinemanager.network.adapter.out.persistence;

import com.airlinemanager.network.application.port.out.RouteAuditRepository;
import com.airlinemanager.network.domain.model.AirportMarket;
import com.airlinemanager.network.domain.model.AirportRef;
import com.airlinemanager.network.domain.model.AuditId;
import com.airlinemanager.network.domain.model.AuditResult;
import com.airlinemanager.network.domain.model.AuditStatus;
import com.airlinemanager.network.domain.model.CancelReason;
import com.airlinemanager.network.domain.model.Coordinates;
import com.airlinemanager.network.domain.model.HubId;
import com.airlinemanager.network.domain.model.Iata;
import com.airlinemanager.network.domain.model.Money;
import com.airlinemanager.network.domain.model.PlayerId;
import com.airlinemanager.network.domain.model.RequestId;
import com.airlinemanager.network.domain.model.RouteAudit;
import com.airlinemanager.network.domain.model.RouteQuote;
import com.airlinemanager.network.domain.model.WeeklyDemand;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
class RouteAuditPersistenceAdapter implements RouteAuditRepository {

    private final RouteAuditSpringDataRepository repository;

    RouteAuditPersistenceAdapter(RouteAuditSpringDataRepository repository) {
        this.repository = repository;
    }

    @Override
    public Optional<RouteAudit> findById(AuditId id) {
        return repository.findById(id.value()).map(RouteAuditPersistenceAdapter::toDomain);
    }

    @Override
    public Optional<RouteAudit> findByIdForUpdate(AuditId id) {
        return repository.findByIdForUpdate(id.value()).map(RouteAuditPersistenceAdapter::toDomain);
    }

    @Override
    public Optional<RouteAudit> findByDebitRequestIdForUpdate(RequestId requestId) {
        return repository.findByDebitRequestIdForUpdate(requestId.value()).map(RouteAuditPersistenceAdapter::toDomain);
    }

    @Override
    public List<RouteAudit> findByPlayer(PlayerId playerId, Iata from, Iata to) {
        // Filtered here rather than with "(:p IS NULL OR ...)": Postgres cannot type an untyped null
        // parameter, and a player's audits are few.
        return repository.findByPlayerIdOrderByRequestedAtDescAuditIdAsc(playerId.value()).stream()
                .filter(e -> from == null || from.code().equals(e.getOrigin().getIata()))
                .filter(e -> to == null || to.code().equals(e.getDestination().getIata()))
                .map(RouteAuditPersistenceAdapter::toDomain).toList();
    }

    @Override
    public List<RouteAudit> findOverdueForUpdateSkipLocked(Instant cutoff, int limit) {
        return repository.findOverdueForUpdateSkipLocked(cutoff, limit).stream().map(RouteAuditPersistenceAdapter::toDomain).toList();
    }

    @Override
    public List<AuditId> findPendingRequestedAtOrBefore(Instant cutoff, int limit) {
        return repository.findIdsByStatusRequestedAtOrBefore(AuditStatus.PENDING_PAYMENT.name(), cutoff,
                PageRequest.of(0, limit)).stream().map(AuditId::new).toList();
    }

    @Override
    public RouteAudit save(RouteAudit audit) {
        RouteAuditJpaEntity entity = repository.findById(audit.id().value()).orElseGet(() -> newRow(audit));
        entity.apply(audit.status().name(),
                audit.cancelReason().map(CancelReason::code).orElse(null),
                audit.refundRequestId().map(RequestId::value).orElse(null),
                audit.completedAt().orElse(null),
                audit.cancelledAt().orElse(null),
                audit.result().map(RouteAuditPersistenceAdapter::toColumns).orElse(null));
        return toDomain(repository.saveAndFlush(entity));
    }

    private static RouteAuditJpaEntity newRow(RouteAudit audit) {
        return RouteAuditJpaEntity.newRow(audit.id().value(), audit.playerId().value(), audit.hubId().value(),
                toColumns(audit.origin()), toColumns(audit.destination()), audit.distanceKm(), audit.cost().amount(),
                audit.debitRequestId().value(), audit.requestedAt());
    }

    private static AirportMarketColumns toColumns(AirportMarket m) {
        return new AirportMarketColumns(m.iata().code(), m.location().latitude(), m.location().longitude(),
                m.runwayCategory(), m.annualPassengers(), m.trafficStars(), m.taxPerFlight());
    }

    private static RouteAuditJpaEntity.Result toColumns(AuditResult r) {
        RouteQuote q = r.quote();
        return new RouteAuditJpaEntity.Result(r.routeCategory(), r.trafficStars(), r.taxPerFlight(),
                r.demand().economy(), r.demand().business(), r.demand().first(), q.grossPrice().amount(),
                q.discountPercent(), q.price().amount(), q.routesOpenedAtHub(), q.nextDiscountPercent());
    }

    private static AirportMarket toMarket(AirportMarketColumns c) {
        return new AirportMarket(new AirportRef(new Iata(c.getIata()), new Coordinates(c.getLat(), c.getLon())),
                c.getRunwayCategory(), c.getAnnualPassengers(), c.getTrafficStars(), c.getTaxPerFlight());
    }

    private static RouteAudit toDomain(RouteAuditJpaEntity e) {
        RouteAuditJpaEntity.Result r = e.getResult();
        AuditResult result = r == null ? null : new AuditResult(e.getDistanceKm(), r.routeCategory(),
                r.trafficStars(), r.taxPerFlight(),
                new WeeklyDemand(r.demandEconomy(), r.demandBusiness(), r.demandFirst()),
                new RouteQuote(e.getDistanceKm(), Money.cash(r.grossPrice()), r.discountPercent(),
                        Money.cash(r.price()), r.routesOpenedAtHub(), r.nextDiscountPercent()));
        UUID refund = e.getRefundRequestId();
        return RouteAudit.restore(new AuditId(e.getId()), new PlayerId(e.getPlayerId()), new HubId(e.getHubId()),
                toMarket(e.getOrigin()), toMarket(e.getDestination()), e.getDistanceKm(), Money.cash(e.getCost()),
                new RequestId(e.getDebitRequestId()), AuditStatus.valueOf(e.getStatus()),
                e.getCancelReason() == null ? null : new CancelReason(e.getCancelReason()),
                refund == null ? null : new RequestId(refund), e.getRequestedAt(), e.getCompletedAt(),
                e.getCancelledAt(), result);
    }
}
