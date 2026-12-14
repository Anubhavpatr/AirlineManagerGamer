package com.airlinemanager.operations.adapter.out.persistence;

import com.airlinemanager.operations.application.port.out.SpendingLevels;
import com.airlinemanager.operations.domain.model.PlayerId;
import com.airlinemanager.operations.domain.model.SpendingChange;
import com.airlinemanager.operations.domain.model.SpendingLevel;
import com.airlinemanager.outbox.AdvisoryLocks;
import jakarta.persistence.EntityManager;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.Optional;

/** {@link SpendingLevels} on {@code spending_level_history} (round 9, V3). */
@Repository
class SpendingLevelPersistenceAdapter implements SpendingLevels {

    static final String LOCK_NAMESPACE = "operations.spending";
    private static final PageRequest FIRST = PageRequest.of(0, 1);

    private final SpendingLevelSpringDataRepository repository;
    private final EntityManager entityManager;

    SpendingLevelPersistenceAdapter(SpendingLevelSpringDataRepository repository, EntityManager entityManager) {
        this.repository = repository;
        this.entityManager = entityManager;
    }

    @Override
    public Optional<SpendingChange> findNewestForUpdate(PlayerId playerId) {
        return repository.findNewestForUpdate(playerId.value(), FIRST).stream().findFirst()
                .map(SpendingLevelPersistenceAdapter::toDomain);
    }

    @Override
    public void lockFirstChange(PlayerId playerId) {
        AdvisoryLocks.lockForTransaction(entityManager, AdvisoryLocks.key(LOCK_NAMESPACE, playerId.toString()));
    }

    /** {@code persist} + {@code flush}: a second row for the same day must fail on the PK, not update. */
    @Override
    public void insert(SpendingChange c) {
        entityManager.persist(new SpendingLevelJpaEntity(c.playerId().value(), c.effectiveFrom(), c.level().value(),
                c.changedAtGame()));
        entityManager.flush();
    }

    @Override
    public Optional<SpendingChange> findNewest(PlayerId playerId) {
        return repository.findNewest(playerId.value(), FIRST).stream().findFirst()
                .map(SpendingLevelPersistenceAdapter::toDomain);
    }

    @Override
    public SpendingLevel levelOn(PlayerId playerId, LocalDate day) {
        return repository.findInForceOn(playerId.value(), day, FIRST).stream().findFirst()
                .map(e -> new SpendingLevel(e.getLevel())).orElse(SpendingLevel.NEUTRAL);
    }

    private static SpendingChange toDomain(SpendingLevelJpaEntity e) {
        return new SpendingChange(new PlayerId(e.getPlayerId()), e.getEffectiveFrom(), new SpendingLevel(e.getLevel()),
                e.getChangedAtGame());
    }
}
