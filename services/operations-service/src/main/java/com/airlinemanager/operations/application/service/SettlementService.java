package com.airlinemanager.operations.application.service;

import com.airlinemanager.domaincore.DomainEventPublisher;
import com.airlinemanager.operations.application.port.in.DayOutcome;
import com.airlinemanager.operations.application.port.in.SettleGameDaysUseCase;
import com.airlinemanager.operations.application.port.out.DailyResultRepository;
import com.airlinemanager.operations.application.port.out.GameClockRepository;
import com.airlinemanager.operations.application.port.out.LoanChargeReplica;
import com.airlinemanager.operations.application.port.out.PayrollRateReplica;
import com.airlinemanager.operations.application.port.out.SettlementCursors;
import com.airlinemanager.operations.domain.model.DailyResult;
import com.airlinemanager.operations.domain.model.DaySettlement;
import com.airlinemanager.operations.domain.model.GameCalendar;
import com.airlinemanager.operations.domain.model.GameClock;
import com.airlinemanager.operations.domain.model.LoanCharge;
import com.airlinemanager.operations.domain.model.PayrollRate;
import com.airlinemanager.operations.domain.model.PlayerId;
import com.airlinemanager.operations.domain.model.SettlementCursor;
import com.airlinemanager.operations.domain.model.SettlementStep;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/**
 * Settles complete game days (ADR 0017). Each {@link #settleNext} is one mini transaction for one
 * player and one step: it locks the player's cursor {@code FOR UPDATE SKIP LOCKED} (held elsewhere →
 * {@code BUSY}), lets the cursor decide (domain re-check), and either skips the days beyond the
 * catch-up limit or inserts the next day's {@link DailyResult} (unique {@code (player_id, game_day)}
 * as backstop), advances the cursor and writes the wallet request or {@code DailyResultSettled} to
 * the outbox. Lock order: the cursor row, then the new result row. Markets, segments, the spending level,
 * the allocated research points and the loan charges are plain reads (round 9 brief, B1, B3, B4): the day's
 * characteristics change demand, extras and costs, and {@code loanCharges} is stored on the result. Round 10 (brief
 * B1): the replicated daily payroll is a plain read too, stored on the result as {@code payroll}.
 */
public class SettlementService implements SettleGameDaysUseCase {

    private final SettlementCursors cursors;
    private final DailyResultRepository results;
    private final DayCharacteristics dayCharacteristics;
    private final LoanChargeReplica loans;
    private final PayrollRateReplica payroll;
    private final DomainEventPublisher eventPublisher;
    private final DaySettlement daySettlement;
    private final GameClockRepository clocks;
    private final Clock clock;
    private final int catchUpDays;

    public SettlementService(SettlementCursors cursors, DailyResultRepository results,
                             DayCharacteristics dayCharacteristics, LoanChargeReplica loans,
                             PayrollRateReplica payroll, DomainEventPublisher eventPublisher, DaySettlement daySettlement,
                             GameClockRepository clocks, Clock clock, int catchUpDays) {
        if (catchUpDays < 1) {
            throw new IllegalArgumentException("The catch-up limit is at least one game day");
        }
        this.cursors = cursors;
        this.results = results;
        this.dayCharacteristics = dayCharacteristics;
        this.loans = loans;
        this.payroll = payroll;
        this.eventPublisher = eventPublisher;
        this.daySettlement = daySettlement;
        this.clocks = clocks;
        this.clock = clock;
        this.catchUpDays = catchUpDays;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<LocalDate> lastCompleteGameDay() {
        GameClock gameClock = clocks.current();
        if (!gameClock.isStarted()) {
            return Optional.empty();
        }
        return Optional.of(GameCalendar.dayOf(gameClock.gameTimeAt(clock.instant())).minusDays(1));
    }

    @Override
    @Transactional
    public List<PlayerId> claimDue(PlayerId after, LocalDate lastCompleteDay, int limit) {
        if (limit < 1 || limit > MAX_BATCH) {
            throw new IllegalArgumentException("The batch limit must be 1 to " + MAX_BATCH);
        }
        return cursors.claimDueSkipLocked(after, lastCompleteDay, limit);
    }

    @Override
    @Transactional
    public DayOutcome settleNext(PlayerId playerId, LocalDate lastCompleteDay) {
        Optional<SettlementCursor> locked = cursors.findForUpdateSkipLocked(playerId);
        if (locked.isEmpty()) {
            return DayOutcome.of(DayOutcome.Kind.BUSY);
        }
        SettlementCursor cursor = locked.get();
        return switch (cursor.nextStep(lastCompleteDay, catchUpDays)) {
            case SettlementStep.NothingDue n -> DayOutcome.of(DayOutcome.Kind.NOTHING_DUE);
            case SettlementStep.Skip skip -> {
                cursors.save(cursor.skippedThrough(skip.to()));
                yield new DayOutcome(DayOutcome.Kind.SKIPPED, skip.from(), skip.to(), 0, List.of());
            }
            case SettlementStep.Settle settle -> settle(cursor, settle.day());
        };
    }

    private DayOutcome settle(SettlementCursor cursor, LocalDate day) {
        DayCharacteristics.Day d = dayCharacteristics.of(cursor.playerId(), day);
        DaySettlement.Lines lines = daySettlement.linesFor(day, d.segments(), d.markets(), d.effects());
        long loanCharges = LoanCharge.dailyCharges(loans.findByPlayer(cursor.playerId()));
        long dayPayroll = PayrollRate.dailyPayroll(payroll.find(cursor.playerId()));
        DailyResult result = DailyResult.settle(cursor.playerId(), day, lines.lines(), cursor.carriedLoss(),
                loanCharges, dayPayroll, clock.instant());
        results.insert(result);
        cursors.save(cursor.settled(day));
        eventPublisher.publish(result.pullDomainEvents());
        return new DayOutcome(DayOutcome.Kind.SETTLED, day, day, result.netAmount(), lines.routesWithoutMarket());
    }
}
