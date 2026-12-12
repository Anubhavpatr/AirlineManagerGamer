package com.airlinemanager.operations.adapter.out.persistence;

import com.airlinemanager.operations.application.port.out.SettlementCursors;
import com.airlinemanager.operations.domain.model.PlayerId;
import com.airlinemanager.operations.domain.model.SettlementCursor;
import com.airlinemanager.outbox.AdvisoryLocks;
import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
class SettlementCursorPersistenceAdapter implements SettlementCursors {

    static final String LOCK_NAMESPACE = "operations.cursor";
    /** The smallest UUID: "from the start" for the keyset claim. */
    static final UUID BEFORE_ALL = new UUID(0, 0);

    private final SettlementCursorSpringDataRepository repository;
    private final EntityManager entityManager;

    SettlementCursorPersistenceAdapter(SettlementCursorSpringDataRepository repository, EntityManager entityManager) {
        this.repository = repository;
        this.entityManager = entityManager;
    }

    @Override
    public void lockForCreation(PlayerId playerId) {
        AdvisoryLocks.lockForTransaction(entityManager, AdvisoryLocks.key(LOCK_NAMESPACE, playerId.toString()));
    }

    @Override
    public Optional<SettlementCursor> find(PlayerId playerId) {
        return repository.findById(playerId.value()).map(SettlementCursorPersistenceAdapter::toDomain);
    }

    @Override
    public void insert(SettlementCursor cursor) {
        SettlementCursorJpaEntity entity = SettlementCursorJpaEntity.newRow(cursor.playerId().value());
        entity.apply(cursor.lastSettledGameDay(), cursor.carriedLoss());
        repository.saveAndFlush(entity);
    }

    @Override
    public List<PlayerId> claimDueSkipLocked(PlayerId after, LocalDate lastCompleteDay, int limit) {
        return repository.claimDueSkipLocked(after == null ? BEFORE_ALL : after.value(), lastCompleteDay, limit)
                .stream().map(e -> new PlayerId(e.getId())).toList();
    }

    @Override
    public Optional<SettlementCursor> findForUpdateSkipLocked(PlayerId playerId) {
        return repository.findForUpdateSkipLocked(playerId.value()).map(SettlementCursorPersistenceAdapter::toDomain);
    }

    @Override
    public Optional<SettlementCursor> findForUpdate(PlayerId playerId) {
        return repository.findForUpdate(playerId.value()).map(SettlementCursorPersistenceAdapter::toDomain);
    }

    @Override
    public void save(SettlementCursor cursor) {
        SettlementCursorJpaEntity entity = repository.findById(cursor.playerId().value())
                .orElseThrow(() -> new IllegalStateException("No settlement cursor for " + cursor.playerId()));
        entity.apply(cursor.lastSettledGameDay(), cursor.carriedLoss());
        repository.saveAndFlush(entity);
    }

    private static SettlementCursor toDomain(SettlementCursorJpaEntity e) {
        return new SettlementCursor(new PlayerId(e.getId()), e.getLastSettledGameDay(), e.getCarriedLoss());
    }
}
