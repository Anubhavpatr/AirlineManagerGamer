package com.airlinemanager.homeview.adapter.out.persistence;

import com.airlinemanager.homeview.application.port.out.HomeFleetRepository;
import com.airlinemanager.homeview.domain.model.HomeFleet;
import com.airlinemanager.homeview.domain.model.PlayerId;
import com.airlinemanager.outbox.AdvisoryLocks;
import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Repository;

import java.util.Optional;

/** Fleet counters in {@code home_fleet}, locked per player with an advisory lock. */
@Repository
class HomeFleetPersistenceAdapter implements HomeFleetRepository {

    static final String PROJECTION_LOCK_NAMESPACE = "home.fleet";

    private final HomeFleetSpringDataRepository rows;
    private final EntityManager entityManager;

    HomeFleetPersistenceAdapter(HomeFleetSpringDataRepository rows, EntityManager entityManager) {
        this.rows = rows;
        this.entityManager = entityManager;
    }

    @Override
    public Optional<HomeFleet> findById(PlayerId playerId) {
        return rows.findById(playerId.value())
                .map(e -> HomeFleet.restore(playerId, e.getAircraftCount(), e.getUnassignedCount(), e.getOnOrder(),
                        e.getEventAt()));
    }

    @Override
    public void lockForProjection(PlayerId playerId) {
        AdvisoryLocks.lockForTransaction(entityManager,
                AdvisoryLocks.key(PROJECTION_LOCK_NAMESPACE, playerId.toString()));
    }

    @Override
    public void save(HomeFleet fleet) {
        HomeFleetJpaEntity entity = rows.findById(fleet.playerId().value())
                .orElseGet(() -> HomeFleetJpaEntity.newRow(fleet.playerId().value()));
        entity.apply(fleet.aircraftCount(), fleet.unassignedCount(), fleet.onOrderCount(),
                fleet.eventAt().orElseThrow());
        rows.saveAndFlush(entity);
    }
}
