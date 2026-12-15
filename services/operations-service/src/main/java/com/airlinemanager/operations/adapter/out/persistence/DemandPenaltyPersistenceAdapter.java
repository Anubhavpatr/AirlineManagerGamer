package com.airlinemanager.operations.adapter.out.persistence;

import com.airlinemanager.operations.application.port.out.DemandPenaltyHistory;
import com.airlinemanager.operations.domain.model.DemandPenaltyChange;
import com.airlinemanager.operations.domain.model.PlayerId;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.Optional;

/**
 * {@link DemandPenaltyHistory} on {@code cargo_demand_penalty_history} (round 13, V8). Lock site (ADR 0019): the first
 * row of a player and day by {@code INSERT … ON CONFLICT DO NOTHING}, a later event of the same day under
 * {@code PESSIMISTIC_WRITE} on that row.
 */
@Repository
class DemandPenaltyPersistenceAdapter implements DemandPenaltyHistory {

    private static final PageRequest FIRST = PageRequest.of(0, 1);

    private final DemandPenaltySpringDataRepository repository;

    DemandPenaltyPersistenceAdapter(DemandPenaltySpringDataRepository repository) {
        this.repository = repository;
    }

    @Override
    public boolean insertIfAbsent(DemandPenaltyChange c) {
        return repository.insertIfAbsent(c.playerId().value(), c.effectiveFrom(), c.penaltyBp(), c.changedAt()) == 1;
    }

    @Override
    public Optional<DemandPenaltyChange> findForUpdate(PlayerId playerId, LocalDate effectiveFrom) {
        return repository.findForUpdate(playerId.value(), effectiveFrom).map(DemandPenaltyPersistenceAdapter::toDomain);
    }

    @Override
    public void save(DemandPenaltyChange c) {
        DemandPenaltyJpaEntity entity = repository.findById(
                        new DemandPenaltyJpaEntity.Key(c.playerId().value(), c.effectiveFrom()))
                .orElseThrow(() -> new IllegalStateException("No cargo_demand_penalty_history row " + c.playerId()
                        + " " + c.effectiveFrom()));
        entity.apply(c.penaltyBp(), c.changedAt());
        repository.saveAndFlush(entity);
    }

    @Override
    public int penaltyBpOn(PlayerId playerId, LocalDate day) {
        return repository.findInForceOn(playerId.value(), day, FIRST).stream().findFirst()
                .map(DemandPenaltyJpaEntity::getPenaltyBp).orElse(0);
    }

    private static DemandPenaltyChange toDomain(DemandPenaltyJpaEntity e) {
        return new DemandPenaltyChange(new PlayerId(e.getPlayerId()), e.getEffectiveFrom(), e.getPenaltyBp(),
                e.getChangedAt());
    }
}
