package com.airlinemanager.staff.application.service;

import com.airlinemanager.domaincore.DomainEventPublisher;
import com.airlinemanager.staff.application.port.in.PayPayrollUseCase;
import com.airlinemanager.staff.application.port.out.GameClockRepository;
import com.airlinemanager.staff.application.port.out.PayrollRepository;
import com.airlinemanager.staff.application.port.out.WorkforcePayroll;
import com.airlinemanager.staff.domain.model.GameClock;
import com.airlinemanager.staff.domain.model.PayrollCursor;
import com.airlinemanager.staff.domain.model.PayrollDay;
import com.airlinemanager.staff.domain.model.PlayerId;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/**
 * The daily payroll (round 10 brief, A). {@link #payNext} is one mini transaction for one player and one day: the
 * cursor {@code FOR UPDATE SKIP LOCKED} (held elsewhere → {@code BUSY}), the domain re-check
 * ({@code PayrollCursor.payNext}), a plain read of the workforce's stored {@code daily_payroll}, then the
 * {@code payroll_day} insert (primary key {@code (player_id, game_day)}: the backstop) and the
 * {@code staff.payroll} debit in the outbox. Lock order: the cursor row, then the new day row.
 */
public class PayrollService implements PayPayrollUseCase {

    private final PayrollRepository payroll;
    private final WorkforcePayroll workforcePayroll;
    private final DomainEventPublisher eventPublisher;
    private final GameClockRepository clocks;
    private final Clock clock;

    public PayrollService(PayrollRepository payroll, WorkforcePayroll workforcePayroll,
                          DomainEventPublisher eventPublisher, GameClockRepository clocks, Clock clock) {
        this.payroll = payroll;
        this.workforcePayroll = workforcePayroll;
        this.eventPublisher = eventPublisher;
        this.clocks = clocks;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<LocalDate> lastCompleteGameDay() {
        GameClock gameClock = clocks.current();
        if (!gameClock.isStarted()) {
            return Optional.empty();
        }
        return Optional.of(gameClock.gameDayAt(clock.instant()).minusDays(1));
    }

    @Override
    @Transactional
    public List<PlayerId> claimDue(PlayerId after, LocalDate lastCompleteDay, int limit) {
        if (limit < 1 || limit > MAX_BATCH) {
            throw new IllegalArgumentException("The batch limit must be 1 to " + MAX_BATCH);
        }
        return payroll.claimDueSkipLocked(after, lastCompleteDay, limit);
    }

    @Override
    @Transactional
    public DayOutcome payNext(PlayerId playerId, LocalDate lastCompleteDay) {
        Optional<PayrollCursor> locked = payroll.findForUpdateSkipLocked(playerId);
        if (locked.isEmpty()) {
            return DayOutcome.of(DayOutcome.Kind.BUSY);
        }
        PayrollCursor cursor = locked.get();
        Optional<LocalDate> next = cursor.nextDay(lastCompleteDay);
        if (next.isEmpty()) {
            return DayOutcome.of(DayOutcome.Kind.NOTHING_DUE);
        }
        long skipped = cursor.skippedBefore(next.get());
        Optional<PayrollDay> day = cursor.payNext(lastCompleteDay, workforcePayroll.dailyPayroll(playerId),
                clock.instant());
        day.ifPresent(payroll::insertDay);
        payroll.save(cursor);
        eventPublisher.publish(cursor.pullDomainEvents());
        return day.map(d -> new DayOutcome(DayOutcome.Kind.PAID, d.gameDay(), d.amount(), skipped))
                .orElseGet(() -> new DayOutcome(DayOutcome.Kind.ZERO, next.get(), 0, skipped));
    }
}
