package com.airlinemanager.cargo.adapter.out.persistence;

import com.airlinemanager.cargo.application.port.out.CargoDayRepository;
import com.airlinemanager.cargo.domain.model.CargoDay;
import com.airlinemanager.cargo.domain.model.CargoDayStatus;
import com.airlinemanager.cargo.domain.model.PlayerId;
import jakarta.persistence.EntityManager;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Repository;

import java.time.Clock;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Maps {@link CargoDay}. Days are inserted only under the player's {@code cargo_cursor} row lock; the wallet's answer
 * locks the day row itself ({@code PESSIMISTIC_WRITE}, ADR 0019).
 */
@Repository
class CargoDayPersistenceAdapter implements CargoDayRepository {

    private final CargoDaySpringDataRepository repository;
    private final EntityManager entityManager;
    private final Clock clock;

    CargoDayPersistenceAdapter(CargoDaySpringDataRepository repository, EntityManager entityManager, Clock clock) {
        this.repository = repository;
        this.entityManager = entityManager;
        this.clock = clock;
    }

    @Override
    public void insert(CargoDay d) {
        CargoDayJpaEntity row = new CargoDayJpaEntity(d.playerId().value(), d.gameDay(), d.tonnes(), d.revenue(),
                d.flightCosts(), d.serviceCost(), d.net(), d.requestId());
        row.apply(d.status().name(), clock.instant());
        entityManager.persist(row);
        entityManager.flush();
    }

    @Override
    public Optional<CargoDay> findByRequestIdForUpdate(UUID requestId) {
        return repository.findByRequestIdForUpdate(requestId).map(CargoDayPersistenceAdapter::toDomain);
    }

    @Override
    public void save(CargoDay d) {
        CargoDayJpaEntity row = repository.findById(new CargoDayJpaEntity.Key(d.playerId().value(), d.gameDay()))
                .orElseThrow(() -> new IllegalStateException("No cargo_day " + d.playerId() + " " + d.gameDay()));
        row.apply(d.status().name(), clock.instant());
        repository.saveAndFlush(row);
    }

    @Override
    public List<CargoDay> findLatest(PlayerId playerId, int limit) {
        return repository.findLatest(playerId.value(), PageRequest.of(0, limit)).stream()
                .map(CargoDayPersistenceAdapter::toDomain).toList();
    }

    private static CargoDay toDomain(CargoDayJpaEntity e) {
        return CargoDay.restore(new PlayerId(e.getPlayerId()), e.getGameDay(), e.getTonnes(), e.getRevenue(),
                e.getFlightCosts(), e.getServiceCost(), e.getRequestId(), CargoDayStatus.valueOf(e.getStatus()));
    }
}
