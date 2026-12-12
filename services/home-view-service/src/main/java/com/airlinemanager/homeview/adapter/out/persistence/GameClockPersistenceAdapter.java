package com.airlinemanager.homeview.adapter.out.persistence;

import com.airlinemanager.homeview.application.port.out.GameClockRepository;
import com.airlinemanager.homeview.domain.model.GameClock;
import com.airlinemanager.outbox.AdvisoryLocks;
import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Repository;

import java.time.Clock;
import java.util.Optional;

@Repository
class GameClockPersistenceAdapter implements GameClockRepository {

    static final String LOCK_NAMESPACE = "home.game_clock";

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
    public GameClock save(GameClock gameClock) {
        GameClockJpaEntity entity = repository.findById(GameClockJpaEntity.ID).orElseGet(GameClockJpaEntity::newRow);
        entity.apply(gameClock.gameEpoch(), gameClock.startedAt(), gameClock.speed(), gameClock.eventAt(),
                clock.instant());
        return toDomain(repository.saveAndFlush(entity));
    }

    private static GameClock toDomain(GameClockJpaEntity e) {
        return new GameClock(e.getGameEpoch(), e.getStartedAt(), e.getSpeed(), e.getWorldEventAt());
    }
}
