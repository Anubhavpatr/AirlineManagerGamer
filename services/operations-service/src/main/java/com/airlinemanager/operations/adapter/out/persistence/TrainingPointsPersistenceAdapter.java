package com.airlinemanager.operations.adapter.out.persistence;

import com.airlinemanager.operations.application.port.out.TrainingPointsHistory;
import com.airlinemanager.operations.domain.model.Characteristic;
import com.airlinemanager.operations.domain.model.PlayerId;
import com.airlinemanager.operations.domain.model.TrainingPointsChange;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.EnumMap;
import java.util.Map;
import java.util.Optional;

/**
 * {@link TrainingPointsHistory} on {@code training_points_history} (round 12, V7). Lock site (ADR 0019): the first
 * row of a player and day by {@code INSERT … ON CONFLICT DO NOTHING}, a later event of the same day under
 * {@code PESSIMISTIC_WRITE} on that row.
 */
@Repository
class TrainingPointsPersistenceAdapter implements TrainingPointsHistory {

    private static final PageRequest FIRST = PageRequest.of(0, 1);

    private final TrainingPointsSpringDataRepository repository;

    TrainingPointsPersistenceAdapter(TrainingPointsSpringDataRepository repository) {
        this.repository = repository;
    }

    @Override
    public boolean insertIfAbsent(TrainingPointsChange c) {
        Map<Characteristic, Integer> p = c.points();
        return repository.insertIfAbsent(c.playerId().value(), c.effectiveFrom(), p.get(Characteristic.VALUE_FOR_MONEY),
                p.get(Characteristic.COMFORT), p.get(Characteristic.RELIABILITY),
                p.get(Characteristic.ONBOARD_EXPERIENCE), p.get(Characteristic.EXTRAS), p.get(Characteristic.SAFETY),
                c.changedAt()) == 1;
    }

    @Override
    public Optional<TrainingPointsChange> findForUpdate(PlayerId playerId, LocalDate effectiveFrom) {
        return repository.findForUpdate(playerId.value(), effectiveFrom).map(TrainingPointsPersistenceAdapter::toDomain);
    }

    @Override
    public void save(TrainingPointsChange c) {
        TrainingPointsJpaEntity entity = repository.findById(
                        new TrainingPointsJpaEntity.Key(c.playerId().value(), c.effectiveFrom()))
                .orElseThrow(() -> new IllegalStateException("No training_points_history row " + c.playerId()
                        + " " + c.effectiveFrom()));
        Map<Characteristic, Integer> p = c.points();
        entity.apply(p.get(Characteristic.VALUE_FOR_MONEY), p.get(Characteristic.COMFORT),
                p.get(Characteristic.RELIABILITY), p.get(Characteristic.ONBOARD_EXPERIENCE),
                p.get(Characteristic.EXTRAS), p.get(Characteristic.SAFETY), c.changedAt());
        repository.saveAndFlush(entity);
    }

    @Override
    public Map<Characteristic, Integer> pointsOn(PlayerId playerId, LocalDate day) {
        return repository.findInForceOn(playerId.value(), day, FIRST).stream().findFirst()
                .map(e -> toDomain(e).points()).orElseGet(TrainingPointsChange::none);
    }

    private static TrainingPointsChange toDomain(TrainingPointsJpaEntity e) {
        Map<Characteristic, Integer> points = new EnumMap<>(Characteristic.class);
        points.put(Characteristic.VALUE_FOR_MONEY, e.getValueForMoney());
        points.put(Characteristic.COMFORT, e.getComfort());
        points.put(Characteristic.RELIABILITY, e.getReliability());
        points.put(Characteristic.ONBOARD_EXPERIENCE, e.getOnboardExperience());
        points.put(Characteristic.EXTRAS, e.getExtras());
        points.put(Characteristic.SAFETY, e.getSafety());
        return new TrainingPointsChange(new PlayerId(e.getPlayerId()), e.getEffectiveFrom(), points, e.getChangedAt());
    }
}
