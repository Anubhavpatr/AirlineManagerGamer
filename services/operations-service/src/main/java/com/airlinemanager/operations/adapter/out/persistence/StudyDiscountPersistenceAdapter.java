package com.airlinemanager.operations.adapter.out.persistence;

import com.airlinemanager.operations.application.port.out.StudyDiscountRepository;
import com.airlinemanager.operations.domain.model.PlayerId;
import com.airlinemanager.operations.domain.model.StudyDiscount;
import com.airlinemanager.operations.domain.model.StudyDiscounts;
import org.springframework.stereotype.Repository;

import java.time.Clock;
import java.util.Optional;

/** {@link StudyDiscountRepository} on {@code player_study_discount} (round 8, ADR 0028). */
@Repository
class StudyDiscountPersistenceAdapter implements StudyDiscountRepository {

    private final PlayerStudyDiscountSpringDataRepository repository;
    private final Clock clock;

    StudyDiscountPersistenceAdapter(PlayerStudyDiscountSpringDataRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    @Override
    public Optional<StudyDiscounts> find(PlayerId playerId) {
        return repository.findById(playerId.value()).map(StudyDiscountPersistenceAdapter::toDomain);
    }

    @Override
    public StudyDiscounts lockOrCreate(PlayerId playerId) {
        repository.insertIfAbsent(playerId.value(), clock.instant());
        return repository.findByIdForUpdate(playerId.value()).map(StudyDiscountPersistenceAdapter::toDomain)
                .orElseThrow(() -> new IllegalStateException("No study discount row for " + playerId));
    }

    @Override
    public void save(StudyDiscounts d) {
        PlayerStudyDiscountJpaEntity entity = repository.findById(d.playerId().value())
                .orElseThrow(() -> new IllegalStateException("Save after lockOrCreate only: " + d.playerId()));
        entity.apply(d.audit().percent(), d.auditCompletedAt(), d.simulation().percent(), d.simulationCompletedAt(),
                clock.instant());
        repository.saveAndFlush(entity);
    }

    private static StudyDiscounts toDomain(PlayerStudyDiscountJpaEntity e) {
        return new StudyDiscounts(new PlayerId(e.getPlayerId()), StudyDiscount.clamped(e.getAuditPercent()),
                e.getAuditCompletedAt(), StudyDiscount.clamped(e.getSimulationPercent()), e.getSimulationCompletedAt());
    }
}
