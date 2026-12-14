package com.airlinemanager.homeview.adapter.out.persistence;

import com.airlinemanager.homeview.application.port.out.HomeOperationsRepository;
import com.airlinemanager.homeview.domain.model.HomeOperations;
import com.airlinemanager.homeview.domain.model.PlayerId;
import com.airlinemanager.homeview.domain.model.ResultDayEntry;
import com.airlinemanager.outbox.AdvisoryLocks;
import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Repository;

import java.util.Optional;

/** Daily results in {@code home_operations}, locked per player with an advisory lock (ADR 0023). */
@Repository
class HomeOperationsPersistenceAdapter implements HomeOperationsRepository {

    static final String PROJECTION_LOCK_NAMESPACE = "home.operations";

    private final HomeOperationsSpringDataRepository rows;
    private final HomeResultDaySpringDataRepository days;
    private final EntityManager entityManager;

    HomeOperationsPersistenceAdapter(HomeOperationsSpringDataRepository rows, HomeResultDaySpringDataRepository days,
                                     EntityManager entityManager) {
        this.rows = rows;
        this.days = days;
        this.entityManager = entityManager;
    }

    @Override
    public Optional<HomeOperations> findById(PlayerId playerId) {
        return rows.findById(playerId.value())
                .map(e -> HomeOperations.restore(playerId, e.getGameDay(), e.getRevenue(), e.getCosts(), e.getProfit(),
                        e.isUnpaid(), e.getEventAt(), days.findByPlayerIdOrderByGameDay(playerId.value()).stream()
                                .map(d -> new ResultDayEntry(d.getGameDay(), d.getProfit(), d.getStructuralProfit(),
                                        d.getEventAt())).toList()));
    }

    @Override
    public void lockForProjection(PlayerId playerId) {
        AdvisoryLocks.lockForTransaction(entityManager,
                AdvisoryLocks.key(PROJECTION_LOCK_NAMESPACE, playerId.toString()));
    }

    @Override
    public void save(HomeOperations operations) {
        HomeOperationsJpaEntity entity = rows.findById(operations.playerId().value())
                .orElseGet(() -> HomeOperationsJpaEntity.newRow(operations.playerId().value()));
        entity.apply(operations.gameDay().orElseThrow(), operations.revenue().orElse(null),
                operations.costs().orElse(null), operations.profit(), operations.isUnpaid(),
                operations.eventAt().orElseThrow());
        rows.saveAndFlush(entity);
        // The strip holds at most seven rows and changes only under the player's projection lock: rewrite it.
        days.deleteByPlayer(operations.playerId().value());
        days.flush();
        days.saveAllAndFlush(operations.lastSevenDays().stream().map(d -> new HomeResultDayJpaEntity(
                operations.playerId().value(), d.gameDay(), d.profit(), d.structuralProfit(), d.eventAt())).toList());
    }
}
