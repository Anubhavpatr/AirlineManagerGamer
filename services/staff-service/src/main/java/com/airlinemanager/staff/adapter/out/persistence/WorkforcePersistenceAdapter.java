package com.airlinemanager.staff.adapter.out.persistence;

import com.airlinemanager.outbox.AdvisoryLocks;
import com.airlinemanager.staff.application.port.out.WorkforcePayroll;
import com.airlinemanager.staff.application.port.out.WorkforceRepository;
import com.airlinemanager.staff.domain.model.HiringRequest;
import com.airlinemanager.staff.domain.model.HiringStatus;
import com.airlinemanager.staff.domain.model.PlayerId;
import com.airlinemanager.staff.domain.model.Wages;
import com.airlinemanager.staff.domain.model.Workforce;
import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Repository;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Maps {@link Workforce} with its hiring requests. Lock sites (ADR 0019): {@link #lockFirstInsert} (advisory xact
 * lock {@value #LOCK_NAMESPACE}), the workforce row ({@code findByIdForUpdate}) and the hiring timeout claim
 * ({@code FOR UPDATE OF w SKIP LOCKED}). Hiring rows are written only under the workforce row lock.
 */
@Repository
class WorkforcePersistenceAdapter implements WorkforceRepository, WorkforcePayroll {

    static final String LOCK_NAMESPACE = "staff.workforce";

    private final WorkforceSpringDataRepositories.Workforces workforces;
    private final WorkforceSpringDataRepositories.Hirings hirings;
    private final EntityManager entityManager;
    private final Clock clock;

    WorkforcePersistenceAdapter(WorkforceSpringDataRepositories.Workforces workforces,
                                WorkforceSpringDataRepositories.Hirings hirings, EntityManager entityManager,
                                Clock clock) {
        this.workforces = workforces;
        this.hirings = hirings;
        this.entityManager = entityManager;
        this.clock = clock;
    }

    @Override
    public Optional<Workforce> findByIdForUpdate(PlayerId playerId) {
        return workforces.findByIdForUpdate(playerId.value()).map(this::toDomain);
    }

    @Override
    public void lockFirstInsert(PlayerId playerId) {
        AdvisoryLocks.lockForTransaction(entityManager, AdvisoryLocks.key(LOCK_NAMESPACE, playerId.toString()));
    }

    @Override
    public void insert(Workforce workforce) {
        WorkforceJpaEntity entity = new WorkforceJpaEntity(workforce.playerId().value());
        apply(entity, workforce);
        entityManager.persist(entity);
        entityManager.flush();
        saveHirings(workforce);
    }

    @Override
    public void save(Workforce workforce) {
        WorkforceJpaEntity entity = workforces.findById(workforce.playerId().value())
                .orElseThrow(() -> new IllegalStateException("No workforce " + workforce.playerId()));
        apply(entity, workforce);
        saveHirings(workforce);
        entityManager.flush();
    }

    @Override
    public Optional<Workforce> find(PlayerId playerId) {
        return workforces.findById(playerId.value()).map(this::toDomain);
    }

    @Override
    public Optional<HiringRequest> findHiring(PlayerId playerId, UUID requestId) {
        return hirings.findByRequestIdAndPlayerId(requestId, playerId.value())
                .map(WorkforcePersistenceAdapter::toDomain);
    }

    @Override
    public Optional<PlayerId> findPlayerByHiringRequestId(UUID requestId) {
        return hirings.findPlayerIdByRequestId(requestId).map(PlayerId::new);
    }

    @Override
    public List<Workforce> findWithOverdueHiringForUpdateSkipLocked(Instant cutoff, int limit) {
        return workforces.findWithOverdueHiringForUpdateSkipLocked(cutoff, limit).stream().map(this::toDomain)
                .toList();
    }

    @Override
    public long dailyPayroll(PlayerId playerId) {
        return workforces.findDailyPayroll(playerId.value()).orElse(0L);
    }

    // --- mapping -----------------------------------------------------------------------------------------

    private void apply(WorkforceJpaEntity entity, Workforce w) {
        entity.apply(w.hubJobs(), w.routeJobs(), w.aircraftJobs(), w.permanent(), w.wages().agencyPerDay(),
                w.wages().permanentPerDay(), w.wages().hiringCost(), w.dailyPayroll(), clock.instant());
    }

    private void saveHirings(Workforce workforce) {
        Map<UUID, HiringRequestJpaEntity> rows = hirings
                .findByPlayerIdOrderByRequestedAtAscRequestIdAsc(workforce.playerId().value()).stream()
                .collect(Collectors.toMap(HiringRequestJpaEntity::getRequestId, Function.identity()));
        for (HiringRequest h : workforce.hirings()) {
            HiringRequestJpaEntity row = rows.get(h.requestId());
            boolean created = row == null;
            if (created) {
                row = new HiringRequestJpaEntity(h.requestId(), workforce.playerId().value(), h.workers(), h.cost(),
                        h.requestedAt());
            }
            row.apply(h.status().name(), h.resolvedAt().orElse(null), h.hired(), h.refundRequestId().orElse(null),
                    h.refunded());
            if (created) {
                entityManager.persist(row);
            }
        }
    }

    private Workforce toDomain(WorkforceJpaEntity e) {
        List<HiringRequest> requests = hirings.findByPlayerIdOrderByRequestedAtAscRequestIdAsc(e.getPlayerId())
                .stream().map(WorkforcePersistenceAdapter::toDomain).toList();
        return Workforce.restore(new PlayerId(e.getPlayerId()), e.getHubJobs(), e.getRouteJobs(), e.getAircraftJobs(),
                e.getPermanentWorkers(), new Wages(e.getAgencyWage(), e.getPermanentWage(), e.getHiringCost()),
                e.getDailyPayroll(), requests);
    }

    private static HiringRequest toDomain(HiringRequestJpaEntity h) {
        return HiringRequest.restore(h.getRequestId(), h.getWorkers(), h.getCost(), h.getRequestedAt(),
                HiringStatus.valueOf(h.getStatus()), h.getResolvedAt(), h.getHired(), h.getRefundRequestId(),
                h.getRefunded());
    }
}
