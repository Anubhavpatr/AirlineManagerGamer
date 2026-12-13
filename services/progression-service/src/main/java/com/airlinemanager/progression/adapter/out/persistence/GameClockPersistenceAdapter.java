package com.airlinemanager.progression.adapter.out.persistence;

import com.airlinemanager.progression.application.port.out.GameClockRepository;
import com.airlinemanager.progression.domain.model.GameClock;
import com.airlinemanager.outbox.AdvisoryLocks;
import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Repository;

import java.time.Clock;
import java.util.Optional;

/** The one-row {@code game_clock} cache, as in home-view (ADR 0005). */
@Repository
class GameClockPersistenceAdapter implements GameClockRepository {

    static final String LOCK_NAMESPACE = "progression.game_clock";

    private final GameClockSpringDataRepository repository;
    private final EntityManager entityManager;
    private final Clock clock;

    GameClockPersistenceAdapter(GameClockSpringDataRepository repository, EntityManager entityManager, Clock clock) {
        this.repository = repository;
        this.entityManager = entityManager;
        this.clock = clock;
    }

    @Override
    public Optional<GameClock> find() {
        return repository.findById(GameClockJpaEntity.ID).map(GameClockPersistenceAdapter::toDomain);
    }

    @Override
    public void lockForProjection() {
        AdvisoryLocks.lockForTransaction(entityManager, AdvisoryLocks.key(LOCK_NAMESPACE, "main"));
    }

    @Override
    public void save(GameClock gameClock) {
        GameClockJpaEntity entity = repository.findById(GameClockJpaEntity.ID).orElseGet(GameClockJpaEntity::newRow);
        entity.apply(gameClock.gameEpoch(), gameClock.startedAt(), gameClock.speed(), gameClock.eventAt(),
                clock.instant());
        repository.saveAndFlush(entity);
    }

    private static GameClock toDomain(GameClockJpaEntity e) {
        return new GameClock(e.getGameEpoch(), e.getStartedAt(), e.getSpeed(), e.getWorldEventAt());
    }
}
