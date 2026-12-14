package com.airlinemanager.progression.adapter.out.persistence;

import com.airlinemanager.outbox.AdvisoryLocks;
import com.airlinemanager.progression.application.port.out.CharacteristicPointsRepository;
import com.airlinemanager.progression.domain.model.Characteristic;
import com.airlinemanager.progression.domain.model.CharacteristicPoints;
import com.airlinemanager.progression.domain.model.PlayerId;
import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Repository;

import java.time.Clock;
import java.time.Instant;
import java.util.EnumMap;
import java.util.Map;
import java.util.Optional;

@Repository
class CharacteristicPointsPersistenceAdapter implements CharacteristicPointsRepository {

    static final String LOCK_NAMESPACE = "progression.points";

    private final CharacteristicPointsSpringDataRepository repository;
    private final EntityManager entityManager;
    private final Clock clock;

    CharacteristicPointsPersistenceAdapter(CharacteristicPointsSpringDataRepository repository,
                                           EntityManager entityManager, Clock clock) {
        this.repository = repository;
        this.entityManager = entityManager;
        this.clock = clock;
    }

    @Override
    public Optional<CharacteristicPoints> findByIdForUpdate(PlayerId playerId) {
        return repository.findByIdForUpdate(playerId.value()).map(CharacteristicPointsPersistenceAdapter::toDomain);
    }

    @Override
    public void lockFirstInsert(PlayerId playerId) {
        AdvisoryLocks.lockForTransaction(entityManager, AdvisoryLocks.key(LOCK_NAMESPACE, playerId.toString()));
    }

    @Override
    public void save(CharacteristicPoints points) {
        CharacteristicPointsJpaEntity entity = repository.findById(points.playerId().value())
                .orElseGet(() -> new CharacteristicPointsJpaEntity(points.playerId().value()));
        entity.apply(points.unallocated(), points.allocated(Characteristic.VALUE_FOR_MONEY),
                points.allocated(Characteristic.COMFORT), points.allocated(Characteristic.RELIABILITY),
                points.allocated(Characteristic.ONBOARD_EXPERIENCE), points.allocated(Characteristic.EXTRAS),
                clock.instant());
        repository.saveAndFlush(entity);
    }

    @Override
    public Optional<CharacteristicPoints> find(PlayerId playerId) {
        return repository.findById(playerId.value()).map(CharacteristicPointsPersistenceAdapter::toDomain);
    }

    @Override
    public boolean recordGrant(PlayerId playerId, String researchId, long points, Instant at) {
        return repository.insertGrantIfAbsent(playerId.value(), researchId, points, at) == 1;
    }

    private static CharacteristicPoints toDomain(CharacteristicPointsJpaEntity e) {
        Map<Characteristic, Integer> allocated = new EnumMap<>(Characteristic.class);
        allocated.put(Characteristic.VALUE_FOR_MONEY, e.getValueForMoney());
        allocated.put(Characteristic.COMFORT, e.getComfort());
        allocated.put(Characteristic.RELIABILITY, e.getReliability());
        allocated.put(Characteristic.ONBOARD_EXPERIENCE, e.getOnboardExperience());
        allocated.put(Characteristic.EXTRAS, e.getExtras());
        return CharacteristicPoints.restore(new PlayerId(e.getPlayerId()), e.getUnallocated(), allocated);
    }
}
