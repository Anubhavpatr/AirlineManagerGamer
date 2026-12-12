package com.airlinemanager.operations.domain;

import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.operations.domain.model.FlownSegment;
import com.airlinemanager.operations.domain.model.GameCalendar;
import com.airlinemanager.operations.domain.model.GameClock;
import com.airlinemanager.operations.domain.model.WeeklyDepartures;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

import static com.airlinemanager.operations.domain.Fixtures.MONDAY;
import static com.airlinemanager.operations.domain.Fixtures.SUNDAY;
import static com.airlinemanager.operations.domain.Fixtures.segment;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CalendarAndSegmentTest {

    private static final int SUNDAY_START = 6 * 1440;
    private static final WeeklyDepartures WEEKEND_AND_MONDAY = WeeklyDepartures.of(
            List.of(SUNDAY_START + 1200, 0, SUNDAY_START + 600, GameCalendar.WEEK_MINUTES - 1));

    @Test
    void weekdaysStartOnMonday() {
        assertThat(GameCalendar.weekdayIndex(MONDAY)).isZero();
        assertThat(GameCalendar.weekdayIndex(SUNDAY)).isEqualTo(6);
        assertThat(GameCalendar.dayOf(Instant.parse("2026-12-20T23:59:59Z"))).isEqualTo(SUNDAY);
    }

    @Test
    void aDepartureMinuteFliesOnItsWeekdayIncludingTheLastMinuteOfSunday() {
        assertThat(WEEKEND_AND_MONDAY.minutes()).isSorted();
        assertThat(WEEKEND_AND_MONDAY.perWeek()).isEqualTo(4);
        assertThat(WEEKEND_AND_MONDAY.countOnWeekday(0)).isEqualTo(1);
        assertThat(WEEKEND_AND_MONDAY.countOnWeekday(6)).isEqualTo(3);
        assertThat(WEEKEND_AND_MONDAY.instantsOn(SUNDAY)).containsExactly(
                Instant.parse("2026-12-20T10:00:00Z"), Instant.parse("2026-12-20T20:00:00Z"),
                Instant.parse("2026-12-20T23:59:00Z"));
        assertThat(WEEKEND_AND_MONDAY.instantsOn(MONDAY)).containsExactly(Instant.parse("2026-12-14T00:00:00Z"));
    }

    @Test
    void departuresOutsideTheWeekAreRejected() {
        assertThatThrownBy(() -> WeeklyDepartures.of(List.of(GameCalendar.WEEK_MINUTES)))
                .isInstanceOf(InvariantViolationException.class);
        assertThatThrownBy(() -> WeeklyDepartures.of(List.of(-1))).isInstanceOf(InvariantViolationException.class);
    }

    @Test
    void aSegmentCountsOnlyDeparturesInItsHalfOpenInterval() {
        FlownSegment fromNoon = segment(WEEKEND_AND_MONDAY, Instant.parse("2026-12-20T12:00:00Z"));
        assertThat(fromNoon.departuresOn(SUNDAY)).isEqualTo(2);

        FlownSegment untilTwentyHundred = fromNoon.closedAt(Instant.parse("2026-12-20T20:00:00Z"));
        assertThat(untilTwentyHundred.isOpen()).isFalse();
        assertThat(untilTwentyHundred.departuresOn(SUNDAY)).isZero();

        FlownSegment fromTen = segment(WEEKEND_AND_MONDAY, Instant.parse("2026-12-20T10:00:00Z"));
        assertThat(fromTen.departuresOn(SUNDAY)).isEqualTo(3);
        assertThat(fromTen.departuresOn(MONDAY)).as("before the segment started").isZero();
        assertThat(fromTen.departuresOn(MONDAY.plusDays(7))).isEqualTo(1);
    }

    @Test
    void closingTwiceOrBeforeTheStartKeepsTheSegmentSane() {
        Instant start = Instant.parse("2026-12-20T12:00:00Z");
        FlownSegment closed = segment(WEEKEND_AND_MONDAY, start).closedAt(start.minusSeconds(60));
        assertThat(closed.toGame()).isEqualTo(start);
        assertThat(closed.closedAt(start.plusSeconds(3600))).isSameAs(closed);
    }

    @Test
    void gameClockRunsAtItsSpeedFromItsStart() {
        Instant epoch = Instant.parse("2030-01-01T00:00:00Z");
        Instant startedAt = Instant.parse("2026-01-01T00:00:00Z");
        GameClock clock = new GameClock(epoch, startedAt, 60, startedAt);
        assertThat(clock.isStarted()).isTrue();
        assertThat(clock.gameTimeAt(startedAt.plusSeconds(60))).isEqualTo(epoch.plusSeconds(3600));
        assertThat(clock.gameTimeAt(startedAt.minusSeconds(60))).isEqualTo(epoch);
        assertThat(clock.isNewerThan(startedAt.minusSeconds(1))).isTrue();
        assertThat(clock.isNewerThan(startedAt.plusSeconds(1))).isFalse();

        assertThat(GameClock.notStarted().isStarted()).isFalse();
        assertThat(GameClock.notStarted().gameTimeAt(startedAt)).isEqualTo(Instant.EPOCH);
    }
}
