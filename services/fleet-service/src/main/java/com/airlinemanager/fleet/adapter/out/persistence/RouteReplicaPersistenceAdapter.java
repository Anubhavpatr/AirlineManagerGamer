package com.airlinemanager.fleet.adapter.out.persistence;

import com.airlinemanager.fleet.application.port.out.RouteReplica;
import com.airlinemanager.fleet.domain.model.Iata;
import com.airlinemanager.fleet.domain.model.OwnedRoute;
import com.airlinemanager.fleet.domain.model.PlayerId;
import com.airlinemanager.fleet.domain.model.RouteId;
import com.airlinemanager.fleet.domain.model.RouteStatus;
import com.airlinemanager.fleet.domain.model.RunwayCategory;
import com.airlinemanager.outbox.AdvisoryLocks;
import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
class RouteReplicaPersistenceAdapter implements RouteReplica {

    static final String REPLICATION_LOCK_NAMESPACE = "fleet.route_replica";

    private final RouteReplicaSpringDataRepository repository;
    private final EntityManager entityManager;

    RouteReplicaPersistenceAdapter(RouteReplicaSpringDataRepository repository, EntityManager entityManager) {
        this.repository = repository;
        this.entityManager = entityManager;
    }

    @Override
    public void lockForReplication(RouteId id) {
        AdvisoryLocks.lockForTransaction(entityManager, AdvisoryLocks.key(REPLICATION_LOCK_NAMESPACE, id.toString()));
    }

    @Override
    public Optional<OwnedRoute> findById(RouteId id) {
        return repository.findById(id.value()).map(RouteReplicaPersistenceAdapter::toDomain);
    }

    @Override
    public Optional<OwnedRoute> findByIdForShare(RouteId id) {
        return repository.findByIdForShare(id.value()).map(RouteReplicaPersistenceAdapter::toDomain);
    }

    @Override
    public Optional<OwnedRoute> findByIdForUpdate(RouteId id) {
        return repository.findByIdForUpdate(id.value()).map(RouteReplicaPersistenceAdapter::toDomain);
    }

    @Override
    public void save(OwnedRoute route) {
        RouteReplicaJpaEntity entity = repository.findById(route.id().value())
                .orElseGet(() -> RouteReplicaJpaEntity.newRow(route.id().value(), route.playerId().value()));
        entity.apply(route.from() == null ? null : route.from().code(), route.to() == null ? null : route.to().code(),
                route.distanceKm(), route.status().name(),
                route.fromCategory() == null ? null : (short) route.fromCategory().value(),
                route.toCategory() == null ? null : (short) route.toCategory().value());
        repository.saveAndFlush(entity);
    }

    private static OwnedRoute toDomain(RouteReplicaJpaEntity e) {
        return new OwnedRoute(new RouteId(e.getId()), new PlayerId(e.getPlayerId()),
                e.getFromIata() == null ? null : new Iata(e.getFromIata()),
                e.getToIata() == null ? null : new Iata(e.getToIata()),
                e.getDistanceKm(), RouteStatus.valueOf(e.getStatus()),
                e.getFromRunwayCategory() == null ? null : new RunwayCategory(e.getFromRunwayCategory()),
                e.getToRunwayCategory() == null ? null : new RunwayCategory(e.getToRunwayCategory()));
    }
}
