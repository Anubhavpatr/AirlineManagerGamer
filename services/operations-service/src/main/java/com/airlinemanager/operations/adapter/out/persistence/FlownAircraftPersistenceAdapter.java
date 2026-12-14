package com.airlinemanager.operations.adapter.out.persistence;

import com.airlinemanager.operations.application.port.out.FlownAircraftReplica;
import com.airlinemanager.operations.domain.model.AircraftId;
import com.airlinemanager.operations.domain.model.FlownSegment;
import com.airlinemanager.operations.domain.model.PlayerId;
import com.airlinemanager.operations.domain.model.RouteId;
import com.airlinemanager.operations.domain.model.Seats;
import com.airlinemanager.operations.domain.model.WeeklyDepartures;
import com.airlinemanager.outbox.AdvisoryLocks;
import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

@Repository
class FlownAircraftPersistenceAdapter implements FlownAircraftReplica {

    static final String LOCK_NAMESPACE = "operations.aircraft";

    private final FlownAircraftSpringDataRepository repository;
    private final EntityManager entityManager;

    FlownAircraftPersistenceAdapter(FlownAircraftSpringDataRepository repository, EntityManager entityManager) {
        this.repository = repository;
        this.entityManager = entityManager;
    }

    @Override
    public void lockAircraft(AircraftId aircraftId) {
        AdvisoryLocks.lockForTransaction(entityManager, AdvisoryLocks.key(LOCK_NAMESPACE, aircraftId.toString()));
    }

    @Override
    public Optional<FlownSegment> findOpenForUpdate(AircraftId aircraftId) {
        return repository.findOpenForUpdate(aircraftId.value()).map(FlownAircraftPersistenceAdapter::toDomain);
    }

    @Override
    public void save(FlownSegment s) {
        Optional<FlownAircraftJpaEntity> existing = repository.findById(s.segmentId());
        if (existing.isPresent()) {
            FlownAircraftJpaEntity entity = existing.get();
            entity.closeAt(s.toGame());
            repository.saveAndFlush(entity);
            return;
        }
        repository.saveAndFlush(FlownAircraftJpaEntity.newRow(s.segmentId(), s.aircraftId().value(),
                s.routeId().value(), s.playerId().value(), s.seats().economy(), s.seats().business(),
                s.seats().first(), s.cabinUnits(), s.cruiseKmh(), s.distanceKm(),
                s.departures().minutes().stream().mapToInt(Integer::intValue).toArray(), s.fromGame(), s.toGame(),
                s.roundTripMinutes()));
    }

    @Override
    public List<FlownSegment> findByPlayerOverlapping(PlayerId playerId, Instant fromGame, Instant toGame) {
        return repository.findByPlayerOverlapping(playerId.value(), fromGame, toGame).stream()
                .map(FlownAircraftPersistenceAdapter::toDomain).toList();
    }

    @Override
    public List<FlownSegment> findOpenByRoute(RouteId routeId) {
        return repository.findOpenByRoute(routeId.value()).stream().map(FlownAircraftPersistenceAdapter::toDomain).toList();
    }

    private static FlownSegment toDomain(FlownAircraftJpaEntity e) {
        return new FlownSegment(e.getId(), new AircraftId(e.getAircraftId()), new RouteId(e.getRouteId()),
                new PlayerId(e.getPlayerId()), new Seats(e.getEconomySeats(), e.getBusinessSeats(), e.getFirstSeats()),
                e.getCabinUnits(), e.getCruiseKmh(), e.getDistanceKm(),
                WeeklyDepartures.of(Arrays.stream(e.getDepartures()).boxed().toList()), e.getFromGame(), e.getToGame(),
                e.getRoundTripMinutes());
    }
}
