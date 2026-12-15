package com.airlinemanager.fleet.adapter.out.persistence;

import com.airlinemanager.fleet.application.port.out.AircraftRepository;
import com.airlinemanager.fleet.domain.exception.AircraftNotInServiceException;
import com.airlinemanager.fleet.domain.exception.PaymentPendingException;
import com.airlinemanager.fleet.domain.model.Aircraft;
import com.airlinemanager.fleet.domain.model.AircraftId;
import com.airlinemanager.fleet.domain.model.AircraftModelId;
import com.airlinemanager.fleet.domain.model.AircraftStatus;
import com.airlinemanager.fleet.domain.model.Assignment;
import com.airlinemanager.fleet.domain.model.CabinLayout;
import com.airlinemanager.fleet.domain.model.CancelReason;
import com.airlinemanager.fleet.domain.model.ModelSnapshot;
import com.airlinemanager.fleet.domain.model.Money;
import com.airlinemanager.fleet.domain.model.MoneyRequest;
import com.airlinemanager.fleet.domain.model.PlayerId;
import com.airlinemanager.fleet.domain.model.Registration;
import com.airlinemanager.fleet.domain.model.RequestId;
import com.airlinemanager.fleet.domain.model.RequestPurpose;
import com.airlinemanager.fleet.domain.model.RequestState;
import com.airlinemanager.fleet.domain.model.RoundTrip;
import com.airlinemanager.fleet.domain.model.RouteId;
import com.airlinemanager.fleet.domain.model.RunwayCategory;
import com.airlinemanager.fleet.domain.model.WearState;
import com.airlinemanager.fleet.domain.model.WeeklySchedule;
import com.airlinemanager.outbox.AdvisoryLocks;
import jakarta.persistence.EntityManager;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

@Repository
class AircraftPersistenceAdapter implements AircraftRepository {

    static final String REGISTRATION_LOCK_NAMESPACE = "fleet.registration";
    static final String PENDING_REQUEST_INDEX = "ux_money_request_pending";
    static final String SALE_REQUEST_INDEX = "ux_money_request_sale";

    private final AircraftSpringDataRepository repository;
    private final EntityManager entityManager;

    AircraftPersistenceAdapter(AircraftSpringDataRepository repository, EntityManager entityManager) {
        this.repository = repository;
        this.entityManager = entityManager;
    }

    @Override
    public void lockRegistrations(PlayerId playerId) {
        AdvisoryLocks.lockForTransaction(entityManager, AdvisoryLocks.key(REGISTRATION_LOCK_NAMESPACE, playerId.toString()));
    }

    @Override
    public boolean registrationExists(PlayerId playerId, Registration registration) {
        return repository.existsByPlayerIdAndRegistration(playerId.value(), registration.value());
    }

    @Override
    public Optional<Aircraft> findById(AircraftId id) {
        return repository.findWithRequestsById(id.value()).map(AircraftPersistenceAdapter::toDomain);
    }

    @Override
    public Optional<Aircraft> findByIdForUpdate(AircraftId id) {
        return repository.findByIdForUpdate(id.value()).map(AircraftPersistenceAdapter::toDomain);
    }

    @Override
    public Optional<Aircraft> findByIdForUpdateSkipLocked(AircraftId id) {
        return repository.findByIdForUpdateSkipLocked(id.value()).map(AircraftPersistenceAdapter::toDomain);
    }

    @Override
    public List<Aircraft> findOverdueForUpdateSkipLocked(Instant cutoff, int limit) {
        return repository.findOverdueForUpdateSkipLocked(cutoff, limit).stream()
                .map(AircraftPersistenceAdapter::toDomain).toList();
    }

    @Override
    public List<Aircraft> findDeliveryDueForUpdateSkipLocked(Instant now, int limit) {
        return repository.findDeliveryDueForUpdateSkipLocked(now, limit).stream()
                .map(AircraftPersistenceAdapter::toDomain).toList();
    }

    @Override
    public Optional<Aircraft> findByRequestIdForUpdate(RequestId requestId) {
        return repository.findIdByRequestId(requestId.value())
                .flatMap(repository::findByIdForUpdate)
                .map(AircraftPersistenceAdapter::toDomain);
    }

    @Override
    public List<Aircraft> findByPlayer(PlayerId playerId) {
        return repository.findByPlayerIdOrderByOrderedAtDescAircraftIdAsc(playerId.value()).stream()
                .map(AircraftPersistenceAdapter::toDomain).toList();
    }

    @Override
    public List<AircraftId> findWithPendingRequestAtOrBefore(Instant cutoff, int limit) {
        return repository.findIdsWithPendingRequestAtOrBefore(cutoff, PageRequest.of(0, limit)).stream()
                .map(AircraftId::new).toList();
    }

    @Override
    public List<AircraftId> findAssignedTo(RouteId routeId) {
        return repository.findIdsByRouteId(routeId.value()).stream().map(AircraftId::new).toList();
    }

    @Override
    public List<AircraftId> findAssigned(AircraftId after, int limit) {
        PageRequest page = PageRequest.of(0, limit);
        List<UUID> ids = after == null ? repository.findAssignedIds(page)
                : repository.findAssignedIdsAfter(after.value(), page);
        return ids.stream().map(AircraftId::new).toList();
    }

    /**
     * Updates the managed row when the aircraft was loaded in this transaction (no extra query);
     * otherwise inserts a new row. Money requests are matched by id: new ones are added, known ones
     * updated (none is ever removed). Flushes so a unique-index violation surfaces here.
     */
    @Override
    public Aircraft save(Aircraft aircraft) {
        AircraftJpaEntity entity = repository.findById(aircraft.id().value()).orElseGet(() -> newRow(aircraft));
        fill(entity, aircraft);
        try {
            return toDomain(repository.saveAndFlush(entity));
        } catch (DataIntegrityViolationException e) {
            throw translate(e, aircraft);
        }
    }

    /**
     * {@code INSERT} only (persist and flush): an aircraft whose id already exists fails on the primary key
     * instead of being updated. The order fulfilment's backstop for its v5 ids (ADR 0039).
     */
    @Override
    public Aircraft insert(Aircraft aircraft) {
        AircraftJpaEntity entity = newRow(aircraft);
        fill(entity, aircraft);
        entityManager.persist(entity); // translated to DataIntegrityViolationException by the @Repository proxy
        entityManager.flush();
        return aircraft;
    }

    private static void fill(AircraftJpaEntity entity, Aircraft aircraft) {
        CabinLayout cabin = aircraft.cabin();
        Optional<Assignment> assignment = aircraft.assignment();
        WearState wear = aircraft.wear();
        entity.apply(cabin.economy(), cabin.business(), cabin.first(), aircraft.status().name(),
                aircraft.cancelReason().map(CancelReason::code).orElse(null),
                assignment.map(a -> a.routeId().value()).orElse(null),
                assignment.map(Assignment::weeklyRotations).orElse(null),
                assignment.map(a -> a.roundTrip().minutes()).orElse(null),
                wear.bankedFlownMinutes(), wear.segmentStartedAt(), wear.ageStartedAt(), wear.lastCheckAt(),
                aircraft.deliveredAt().orElse(null), aircraft.deliveryDueAt().orElse(null),
                aircraft.soldAt().orElse(null));
        syncRequests(entity, aircraft.requests());
        syncDepartures(entity, assignment.map(Assignment::departures).orElse(List.of()));
    }

    private static RuntimeException translate(DataIntegrityViolationException e, Aircraft aircraft) {
        if (mentions(e, PENDING_REQUEST_INDEX)) {
            return new PaymentPendingException("Aircraft " + aircraft.registration() + " already waits for a payment");
        }
        if (mentions(e, SALE_REQUEST_INDEX)) {
            // Unreachable under the row lock; the index is the backstop (ADR 0020).
            return new AircraftNotInServiceException("Aircraft " + aircraft.registration() + " is already sold");
        }
        return e;
    }

    private static void syncRequests(AircraftJpaEntity entity, List<MoneyRequest> requests) {
        for (MoneyRequest r : requests) {
            MoneyRequestJpaEntity row = entity.getRequests().stream()
                    .filter(existing -> existing.getRequestId().equals(r.requestId().value()))
                    .findFirst()
                    .orElseGet(() -> {
                        MoneyRequestJpaEntity created = MoneyRequestJpaEntity.newRow(r.requestId().value(),
                                r.purpose().name(), r.amount().amount(), r.requestedAt());
                        entity.getRequests().add(created);
                        return created;
                    });
            row.apply(r.state().name(), r.resolvedAt(),
                    r.refundRequestId() == null ? null : r.refundRequestId().value());
        }
    }

    /** Removes the minutes no longer in the week and adds the new ones (the primary key is the minute). */
    private static void syncDepartures(AircraftJpaEntity entity, List<Integer> departures) {
        entity.getDepartures().retainAll(departures);
        entity.getDepartures().addAll(departures);
    }

    private static AircraftJpaEntity newRow(Aircraft a) {
        ModelSnapshot m = a.model();
        return AircraftJpaEntity.newRow(a.id().value(), a.playerId().value(), m.modelId().code(), m.name(),
                m.rangeKm(), m.cruiseKmh(), (short) m.category().value(), m.cabinUnits(), m.maxBusiness(),
                m.maxFirst(), m.cargoTonnes(), a.registration().value(), a.price().amount(), a.orderedAt());
    }

    private static boolean mentions(Throwable e, String text) {
        for (Throwable t = e; t != null; t = t.getCause()) {
            if (t.getMessage() != null && t.getMessage().contains(text)) {
                return true;
            }
        }
        return false;
    }

    private static Aircraft toDomain(AircraftJpaEntity e) {
        ModelSnapshot model = new ModelSnapshot(new AircraftModelId(e.getModelId()), e.getModelName(), e.getRangeKm(),
                e.getCruiseKmh(), new RunwayCategory(e.getCategory()), e.getCabinUnits(), e.getMaxBusiness(),
                e.getMaxFirst(), e.getCargoTonnes());
        Assignment assignment = e.getRouteId() == null ? null
                : new Assignment(new RouteId(e.getRouteId()), schedule(e));
        // The entity graphs fetch the requests (a list) together with the departures (a set): the join
        // repeats each request once per departure row, so keep the first row of each request id.
        Set<UUID> seen = new HashSet<>();
        List<MoneyRequest> requests = e.getRequests().stream()
                .filter(r -> seen.add(r.getRequestId()))
                .map(AircraftPersistenceAdapter::toDomain).toList();
        return Aircraft.restore(
                new AircraftId(e.getId()),
                new PlayerId(e.getPlayerId()),
                model,
                new Registration(e.getRegistration()),
                Money.cash(e.getPrice()),
                new CabinLayout(e.getEconomySeats(), e.getBusinessSeats(), e.getFirstSeats()),
                AircraftStatus.valueOf(e.getStatus()),
                assignment,
                new WearState(e.getBankedFlownMinutes(), e.getSegmentStartedAt(), e.getAgeStartedAt(),
                        e.getLastCheckAt()),
                requests,
                e.getCancelReason() == null ? null : new CancelReason(e.getCancelReason()),
                e.getOrderedAt(),
                e.getDeliveredAt(),
                e.getDeliveryDueAt(),
                e.getSoldAt());
    }

    /**
     * The stored week. An assigned row without departure rows was written by a 6a instance during a
     * rolling deploy after V6: it gets the back-to-back week V6 would have back-filled (ADR 0021),
     * and the next save writes it.
     */
    private static WeeklySchedule schedule(AircraftJpaEntity e) {
        RoundTrip roundTrip = new RoundTrip(e.getRoundTripMinutes());
        return e.getDepartures().isEmpty() ? WeeklySchedule.backToBack(roundTrip, e.getWeeklyRotations())
                : WeeklySchedule.of(roundTrip, e.getDepartures());
    }

    private static MoneyRequest toDomain(MoneyRequestJpaEntity r) {
        return new MoneyRequest(new RequestId(r.getRequestId()), RequestPurpose.valueOf(r.getPurpose()),
                Money.cash(r.getAmount()), RequestState.valueOf(r.getState()), r.getRequestedAt(), r.getResolvedAt(),
                r.getRefundRequestId() == null ? null : new RequestId(r.getRefundRequestId()));
    }
}
