package com.airlinemanager.cargo.adapter.out.persistence;

import com.airlinemanager.cargo.application.port.out.FreighterSegments;
import com.airlinemanager.cargo.domain.model.AircraftId;
import com.airlinemanager.cargo.domain.model.FreighterSegment;
import com.airlinemanager.cargo.domain.model.PlayerId;
import com.airlinemanager.cargo.domain.model.RouteId;
import com.airlinemanager.cargo.domain.model.WeeklyDepartures;
import com.airlinemanager.outbox.AdvisoryLocks;
import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/**
 * Maps {@link FreighterSegment}. Lock sites (ADR 0019): advisory xact lock {@code cargo.aircraft:<aircraftId>}, then
 * the aircraft's open segment ({@code PESSIMISTIC_WRITE}).
 */
@Repository
class FreighterSegmentPersistenceAdapter implements FreighterSegments {

    static final String LOCK_NAMESPACE = "cargo.aircraft";

    private final FreighterSegmentSpringDataRepository repository;
    private final EntityManager entityManager;

    FreighterSegmentPersistenceAdapter(FreighterSegmentSpringDataRepository repository, EntityManager entityManager) {
        this.repository = repository;
        this.entityManager = entityManager;
    }

    @Override
    public void lockAircraft(AircraftId aircraftId) {
        AdvisoryLocks.lockForTransaction(entityManager, AdvisoryLocks.key(LOCK_NAMESPACE, aircraftId.toString()));
    }

    @Override
    public Optional<FreighterSegment> findOpenForUpdate(AircraftId aircraftId) {
        return repository.findOpenForUpdate(aircraftId.value()).map(FreighterSegmentPersistenceAdapter::toDomain);
    }

    @Override
    public void save(FreighterSegment s) {
        Optional<FreighterSegmentJpaEntity> existing = repository.findById(s.segmentId());
        if (existing.isPresent()) {
            existing.get().closeAt(s.toGame());
            repository.saveAndFlush(existing.get());
            return;
        }
        repository.saveAndFlush(FreighterSegmentJpaEntity.newRow(s.segmentId(), s.aircraftId().value(),
                s.routeId().value(), s.playerId().value(), s.cargoTonnes(),
                s.departures().minutes().stream().mapToInt(Integer::intValue).toArray(), s.roundTripMinutes(),
                s.fromGame(), s.toGame()));
    }

    @Override
    public List<FreighterSegment> findByPlayerOverlapping(PlayerId playerId, Instant fromGame, Instant toGame) {
        return toDomain(repository.findByPlayerOverlapping(playerId.value(), fromGame, toGame));
    }

    @Override
    public List<FreighterSegment> findOpenByPlayer(PlayerId playerId) {
        return toDomain(repository.findOpenByPlayer(playerId.value()));
    }

    @Override
    public List<FreighterSegment> findOpenByRoute(RouteId routeId) {
        return toDomain(repository.findOpenByRoute(routeId.value()));
    }

    private static List<FreighterSegment> toDomain(List<FreighterSegmentJpaEntity> rows) {
        return rows.stream().map(FreighterSegmentPersistenceAdapter::toDomain).toList();
    }

    private static FreighterSegment toDomain(FreighterSegmentJpaEntity e) {
        return new FreighterSegment(e.getId(), new AircraftId(e.getAircraftId()), new RouteId(e.getRouteId()),
                new PlayerId(e.getPlayerId()), e.getCargoTonnes(),
                WeeklyDepartures.of(Arrays.stream(e.getDepartures()).boxed().toList()), e.getRoundTripMinutes(),
                e.getFromGame(), e.getToGame());
    }
}
