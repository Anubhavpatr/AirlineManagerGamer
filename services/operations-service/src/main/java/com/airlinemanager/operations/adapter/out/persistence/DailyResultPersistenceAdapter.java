package com.airlinemanager.operations.adapter.out.persistence;

import com.airlinemanager.operations.application.port.out.DailyResultRepository;
import com.airlinemanager.operations.domain.model.DailyResult;
import com.airlinemanager.operations.domain.model.PlayerId;
import com.airlinemanager.operations.domain.model.RequestId;
import com.airlinemanager.operations.domain.model.ResultStatus;
import com.airlinemanager.operations.domain.model.RouteDayLine;
import com.airlinemanager.operations.domain.model.RouteId;
import jakarta.persistence.EntityManager;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
class DailyResultPersistenceAdapter implements DailyResultRepository {

    private final DailyResultSpringDataRepository repository;
    private final EntityManager entityManager;

    DailyResultPersistenceAdapter(DailyResultSpringDataRepository repository, EntityManager entityManager) {
        this.repository = repository;
        this.entityManager = entityManager;
    }

    /**
     * {@code persist} + {@code flush}, never {@code merge}: the id is deterministic, so a second result
     * for the same day must fail on the primary key or {@code ux_daily_result_player_day}, not update.
     */
    @Override
    public void insert(DailyResult r) {
        entityManager.persist(new DailyResultJpaEntity(r.requestId().value(), r.playerId().value(), r.gameDay(),
                r.revenue(), r.costs(), r.profit(), r.carriedLoss(), r.loanCharges(), r.payroll(), r.status().name(), r.computedAt(),
                r.resolvedAt().orElse(null),
                r.lines().stream().map(l -> new RouteDayLineEmbeddable(l.routeId().value(), l.passengers(),
                        l.revenue(), l.costs())).toList()));
        entityManager.flush();
    }

    @Override
    public Optional<DailyResult> findByRequestIdForUpdate(RequestId requestId) {
        return repository.findByRequestIdForUpdate(requestId.value()).map(DailyResultPersistenceAdapter::toDomain);
    }

    @Override
    public void save(DailyResult r) {
        DailyResultJpaEntity entity = repository.findById(r.requestId().value())
                .orElseThrow(() -> new IllegalStateException("No daily result " + r.requestId()));
        entity.resolve(r.status().name(), r.resolvedAt().orElse(null));
        repository.saveAndFlush(entity);
    }

    @Override
    public List<DailyResult> findLatest(PlayerId playerId, int days) {
        return repository.findByPlayerIdOrderByGameDayDesc(playerId.value(), PageRequest.of(0, days)).stream()
                .map(DailyResultPersistenceAdapter::toDomain).toList();
    }

    private static DailyResult toDomain(DailyResultJpaEntity e) {
        List<RouteDayLine> lines = e.getLines().stream()
                .map(l -> new RouteDayLine(new RouteId(l.getRouteId()), l.getPassengers(), l.getRevenue(), l.getCosts()))
                .toList();
        return DailyResult.restore(new PlayerId(e.getPlayerId()), e.getGameDay(), lines, e.getCarriedLoss(),
                e.getLoanCharges(), e.getPayroll(), ResultStatus.valueOf(e.getStatus()), e.getComputedAt(), e.getResolvedAt());
    }
}
