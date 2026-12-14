package com.airlinemanager.staff.adapter.out.persistence;

import com.airlinemanager.staff.application.port.out.PayrollRepository;
import com.airlinemanager.staff.domain.model.PayrollCursor;
import com.airlinemanager.staff.domain.model.PayrollDay;
import com.airlinemanager.staff.domain.model.PayrollDayStatus;
import com.airlinemanager.staff.domain.model.PlayerId;
import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Repository;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Maps {@link PayrollCursor} and {@link PayrollDay}. Lock sites (ADR 0019): the claim and the per-player row
 * ({@code FOR UPDATE SKIP LOCKED}), the cursor row for a wallet answer ({@code PESSIMISTIC_WRITE}); day rows are
 * written only under the cursor row lock.
 */
@Repository
class PayrollPersistenceAdapter implements PayrollRepository {

    /** The smallest UUID: "from the start" for the keyset claim. */
    static final UUID BEFORE_ALL = new UUID(0, 0);

    private final PayrollSpringDataRepositories.Cursors cursors;
    private final PayrollSpringDataRepositories.Days days;
    private final EntityManager entityManager;
    private final Clock clock;

    PayrollPersistenceAdapter(PayrollSpringDataRepositories.Cursors cursors, PayrollSpringDataRepositories.Days days,
                              EntityManager entityManager, Clock clock) {
        this.cursors = cursors;
        this.days = days;
        this.entityManager = entityManager;
        this.clock = clock;
    }

    @Override
    public boolean insertIfAbsent(PayrollCursor c) {
        return cursors.insertIfAbsent(c.playerId().value(), c.lastPaidGameDay().orElse(null), c.carriedUnpaid(),
                clock.instant()) == 1;
    }

    @Override
    public List<PlayerId> claimDueSkipLocked(PlayerId after, LocalDate lastCompleteDay, int limit) {
        return cursors.claimDueSkipLocked(after == null ? BEFORE_ALL : after.value(), lastCompleteDay, limit).stream()
                .map(PlayerId::new).toList();
    }

    @Override
    public Optional<PayrollCursor> findForUpdateSkipLocked(PlayerId playerId) {
        return cursors.findForUpdateSkipLocked(playerId.value()).map(PayrollPersistenceAdapter::toDomain);
    }

    @Override
    public Optional<PayrollCursor> findForUpdate(PlayerId playerId) {
        return cursors.findForUpdate(playerId.value()).map(PayrollPersistenceAdapter::toDomain);
    }

    @Override
    public void save(PayrollCursor c) {
        PayrollCursorJpaEntity row = cursors.findById(c.playerId().value())
                .orElseThrow(() -> new IllegalStateException("No payroll_cursor " + c.playerId()));
        row.apply(c.lastPaidGameDay().orElse(null), c.carriedUnpaid(), clock.instant());
        cursors.saveAndFlush(row);
    }

    @Override
    public void insertDay(PayrollDay d) {
        PayrollDayJpaEntity row = new PayrollDayJpaEntity(d.playerId().value(), d.gameDay(), d.requestId(), d.amount(),
                d.requestedAt());
        row.apply(d.status().name(), d.resolvedAt().orElse(null));
        entityManager.persist(row);
        entityManager.flush();
    }

    @Override
    public void saveDay(PayrollDay d) {
        PayrollDayJpaEntity row = days.findById(new PayrollDayJpaEntity.Key(d.playerId().value(), d.gameDay()))
                .orElseThrow(() -> new IllegalStateException("No payroll_day " + d.playerId() + " " + d.gameDay()));
        row.apply(d.status().name(), d.resolvedAt().orElse(null));
        days.saveAndFlush(row);
    }

    @Override
    public Optional<PayrollDay> findDayByRequestId(UUID requestId) {
        return days.findByRequestId(requestId).map(PayrollPersistenceAdapter::toDomain);
    }

    @Override
    public Optional<PlayerId> findPlayerByDayRequestId(UUID requestId) {
        return days.findPlayerIdByRequestId(requestId).map(PlayerId::new);
    }

    @Override
    public Optional<PayrollCursor> find(PlayerId playerId) {
        return cursors.findById(playerId.value()).map(PayrollPersistenceAdapter::toDomain);
    }

    private static PayrollCursor toDomain(PayrollCursorJpaEntity e) {
        return PayrollCursor.restore(new PlayerId(e.getPlayerId()), e.getLastPaidGameDay(), e.getCarriedUnpaid());
    }

    private static PayrollDay toDomain(PayrollDayJpaEntity e) {
        return PayrollDay.restore(new PlayerId(e.getPlayerId()), e.getGameDay(), e.getRequestId(), e.getAmount(),
                e.getRequestedAt(), PayrollDayStatus.valueOf(e.getStatus()), e.getResolvedAt());
    }
}
