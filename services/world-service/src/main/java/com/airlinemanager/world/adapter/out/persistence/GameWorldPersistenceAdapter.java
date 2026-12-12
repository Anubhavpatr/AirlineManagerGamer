package com.airlinemanager.world.adapter.out.persistence;

import com.airlinemanager.outbox.AdvisoryLocks;
import com.airlinemanager.world.application.port.out.GameWorldRepository;
import com.airlinemanager.world.domain.model.GameSpeed;
import com.airlinemanager.world.domain.model.GameWorld;
import com.airlinemanager.world.domain.model.GameWorldId;
import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
class GameWorldPersistenceAdapter implements GameWorldRepository {

    static final String START_LOCK_NAMESPACE = "world.start";

    private final GameWorldSpringDataRepository repository;
    private final EntityManager entityManager;

    GameWorldPersistenceAdapter(GameWorldSpringDataRepository repository, EntityManager entityManager) {
        this.repository = repository;
        this.entityManager = entityManager;
    }

    @Override
    public Optional<GameWorld> findById(GameWorldId id) {
        return repository.findById(id.value()).map(GameWorldPersistenceAdapter::toDomain);
    }

    @Override
    public void lockForStart(GameWorldId id) {
        AdvisoryLocks.lockForTransaction(entityManager, AdvisoryLocks.key(START_LOCK_NAMESPACE, id.value()));
    }

    /** The world is created once and never changed yet, so save only inserts. */
    @Override
    public GameWorld save(GameWorld world) {
        GameWorldJpaEntity entity = GameWorldJpaEntity.newRow(world.id().value(), world.gameEpoch(),
                world.startedAt(), world.speed().factor());
        return toDomain(repository.saveAndFlush(entity));
    }

    private static GameWorld toDomain(GameWorldJpaEntity e) {
        return GameWorld.restore(new GameWorldId(e.getId()), e.getGameEpoch(), e.getStartedAt(),
                new GameSpeed(e.getSpeed()));
    }
}
