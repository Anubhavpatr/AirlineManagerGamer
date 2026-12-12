package com.airlinemanager.research.application.service;

import com.airlinemanager.research.application.port.out.GameClockRepository;
import com.airlinemanager.research.domain.model.GameCalendar;
import com.airlinemanager.research.domain.model.GameClock;

import java.time.Clock;
import java.time.LocalDate;
import java.util.Optional;

/** The current game day from the cached World clock. */
final class GameDays {

    private GameDays() {
    }

    /** Empty while the game clock has not started. */
    static Optional<LocalDate> today(GameClockRepository clocks, Clock clock) {
        GameClock gameClock = clocks.current();
        if (!gameClock.isStarted()) {
            return Optional.empty();
        }
        return Optional.of(GameCalendar.dayOf(gameClock.gameTimeAt(clock.instant())));
    }

    /** The current game day; the game epoch's day before the start. */
    static LocalDate todayOrEpoch(GameClockRepository clocks, Clock clock) {
        return GameCalendar.dayOf(clocks.current().gameTimeAt(clock.instant()));
    }
}
