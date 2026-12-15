package com.airlinemanager.cargo.application.service;

import com.airlinemanager.cargo.application.port.in.SettleCargoDaysUseCase;
import com.airlinemanager.cargo.application.port.out.CargoCursorRepository;
import com.airlinemanager.cargo.application.port.out.CargoDayRepository;
import com.airlinemanager.cargo.application.port.out.CargoMarketRepository;
import com.airlinemanager.cargo.application.port.out.CargoServicesRepository;
import com.airlinemanager.cargo.application.port.out.DomainEventPublisher;
import com.airlinemanager.cargo.application.port.out.FreighterSegments;
import com.airlinemanager.cargo.application.port.out.GameClockRepository;
import com.airlinemanager.cargo.domain.model.CargoCursor;
import com.airlinemanager.cargo.domain.model.CargoDay;
import com.airlinemanager.cargo.domain.model.CargoMarket;
import com.airlinemanager.cargo.domain.model.CargoRouteLine;
import com.airlinemanager.cargo.domain.model.CargoSettings;
import com.airlinemanager.cargo.domain.model.FreighterSegment;
import com.airlinemanager.cargo.domain.model.GameCalendar;
import com.airlinemanager.cargo.domain.model.GameClock;
import com.airlinemanager.cargo.domain.model.PlayerId;
import com.airlinemanager.cargo.domain.model.RouteId;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * The daily cargo settlement (ADR 0044). {@link #settleNext} is one mini transaction for one player and one day: the
 * cursor {@code FOR UPDATE SKIP LOCKED} (held elsewhere → {@code BUSY}), the domain re-check, plain reads of the
 * day's segments, rates and settings (all of them fixed once the day is over), then the {@code cargo_day} insert
 * (primary key {@code (player_id, game_day)}: the backstop), its wallet command in the outbox and the cursor. Lock
 * order: the cursor row, then the new day row.
 */
public class CargoSettlementService implements SettleCargoDaysUseCase {

    private final CargoCursorRepository cursors;
    private final CargoDayRepository days;
    private final CargoMarketRepository markets;
    private final FreighterSegments segments;
    private final CargoServicesRepository services;
    private final DomainEventPublisher eventPublisher;
    private final GameClockRepository clocks;
    private final Clock clock;

    public CargoSettlementService(CargoCursorRepository cursors, CargoDayRepository days,
                                  CargoMarketRepository markets, FreighterSegments segments,
                                  CargoServicesRepository services, DomainEventPublisher eventPublisher,
                                  GameClockRepository clocks, Clock clock) {
        this.cursors = cursors;
        this.days = days;
        this.markets = markets;
        this.segments = segments;
        this.services = services;
        this.eventPublisher = eventPublisher;
        this.clocks = clocks;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<LocalDate> lastCompleteGameDay() {
        GameClock gameClock = clocks.current();
        return gameClock.isStarted() ? Optional.of(gameClock.gameDayAt(clock.instant()).minusDays(1))
                : Optional.empty();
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
        Optional<CargoCursor> locked = cursors.findForUpdateSkipLocked(playerId);
        if (locked.isEmpty()) {
            return DayOutcome.of(DayOutcome.Kind.BUSY);
        }
        CargoCursor cursor = locked.get();
        Optional<LocalDate> due = cursor.dueDay(lastCompleteDay);
        if (due.isEmpty()) {
            return DayOutcome.of(DayOutcome.Kind.NOTHING_DUE);
        }
        LocalDate gameDay = due.get();
        Map<RouteId, List<FreighterSegment>> flown = segments.findByPlayerOverlapping(playerId,
                        GameCalendar.startOf(gameDay), GameCalendar.startOf(gameDay.plusDays(1))).stream()
                .collect(Collectors.groupingBy(FreighterSegment::routeId));
        List<CargoRouteLine> lines = lines(playerId, gameDay, flown);
        CargoDay day = CargoDay.settle(playerId, gameDay, lines, clock.instant());
        days.insert(day);
        cursors.save(cursor.settled(gameDay));
        eventPublisher.publish(day.pullDomainEvents());
        return new DayOutcome(DayOutcome.Kind.SETTLED, gameDay, day.net(), cursor.skippedBefore(gameDay),
                flown.size() - lines.size());
    }

    /** One line per flown route that is known; a route whose opening has not arrived earns and costs nothing. */
    private List<CargoRouteLine> lines(PlayerId playerId, LocalDate day,
                                       Map<RouteId, List<FreighterSegment>> byRoute) {
        if (byRoute.isEmpty()) {
            return List.of();
        }
        CargoSettings settings = services.find(playerId).map(s -> s.settingsOn(day)).orElse(CargoSettings.NEUTRAL);
        return markets.findByIds(byRoute.keySet()).stream().filter(m -> !m.isTombstone()).map(m ->
                CargoRouteLine.of(m, day, byRoute.get(m.routeId()), settings)).toList();
    }
}
