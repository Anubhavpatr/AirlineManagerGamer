package com.airlinemanager.fleet.domain;

import com.airlinemanager.fleet.domain.exception.InvalidScheduleException;
import com.airlinemanager.fleet.domain.exception.ScheduleOverlapException;
import com.airlinemanager.fleet.domain.exception.WeeklyHoursExceededException;
import com.airlinemanager.fleet.domain.model.RoundTrip;
import com.airlinemanager.fleet.domain.model.WeeklySchedule;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class WeeklyScheduleTest {

    static final RoundTrip TEN_HOURS = new RoundTrip(600);
    static final int MONDAY = 0;
    static final int SUNDAY_2300 = 6 * 1440 + 23 * 60; // 9,960

    @Test
    void theWeekHas10080Minutes() {
        assertThat(WeeklySchedule.WEEK_MINUTES).isEqualTo(10_080);
    }

    @Test
    void departuresAreSortedAndRotationsAreTheirCount() {
        WeeklySchedule week = WeeklySchedule.of(TEN_HOURS, List.of(5000, 0, 1200));

        assertThat(week.departures()).containsExactly(0, 1200, 5000);
        assertThat(week.rotations()).isEqualTo(3);
        assertThat(week.weeklyMinutes()).isEqualTo(1800);
        assertThat(week).isEqualTo(WeeklySchedule.of(TEN_HOURS, List.of(0, 1200, 5000)));
    }

    @Test
    void touchingBlocksDoNotOverlap() {
        assertThat(WeeklySchedule.of(TEN_HOURS, List.of(0, 600, 1200)).rotations()).isEqualTo(3);
    }

    @Test
    void overlappingBlocksAreRefused() {
        assertThatThrownBy(() -> WeeklySchedule.of(TEN_HOURS, List.of(0, 599)))
                .isInstanceOf(ScheduleOverlapException.class)
                .hasFieldOrPropertyWithValue("code", "fleet.schedule_overlap")
                .hasMessageContaining("Mon 00:00").hasMessageContaining("Mon 09:59");
        assertThatThrownBy(() -> WeeklySchedule.of(TEN_HOURS, List.of(3000, 3000)))
                .as("a duplicate minute is two blocks starting together")
                .isInstanceOf(ScheduleOverlapException.class);
    }

    @Test
    void aSundayBlockMayWrapIntoMonday() {
        // 23:00 Sunday + 10 h ends at 09:00 Monday (minute 540 of the next week).
        assertThat(WeeklySchedule.of(TEN_HOURS, List.of(SUNDAY_2300)).departures()).containsExactly(SUNDAY_2300);
        assertThat(WeeklySchedule.of(TEN_HOURS, List.of(540, SUNDAY_2300)).rotations()).isEqualTo(2);
    }

    @Test
    void theWrappedBlockMustNotOverlapMondaysFirstBlock() {
        assertThatThrownBy(() -> WeeklySchedule.of(TEN_HOURS, List.of(MONDAY, SUNDAY_2300)))
                .isInstanceOf(ScheduleOverlapException.class)
                .hasMessageContaining("Sun 23:00").hasMessageContaining("Mon 00:00");
        assertThatThrownBy(() -> WeeklySchedule.of(TEN_HOURS, List.of(539, SUNDAY_2300)))
                .isInstanceOf(ScheduleOverlapException.class);
    }

    @Test
    void aFullWeekFitsExactly() {
        RoundTrip rt = new RoundTrip(630); // 16 × 630 = 10,080
        WeeklySchedule full = WeeklySchedule.backToBack(rt, 16);
        assertThat(full.utilisationBasisPoints()).isEqualTo(10_000);
        // Shifted by 300 minutes, the last block wraps into Monday and ends exactly at the first one.
        List<Integer> shifted = full.departures().stream().map(d -> d + 300).toList();
        assertThat(WeeklySchedule.of(rt, shifted).utilisationBasisPoints()).isEqualTo(10_000);
    }

    @Test
    void atLeastOneDepartureInsideTheWeek() {
        assertThatThrownBy(() -> WeeklySchedule.of(TEN_HOURS, List.of()))
                .isInstanceOf(InvalidScheduleException.class)
                .hasFieldOrPropertyWithValue("code", "fleet.invalid_schedule");
        assertThatThrownBy(() -> WeeklySchedule.of(TEN_HOURS, null)).isInstanceOf(InvalidScheduleException.class);
        assertThatThrownBy(() -> WeeklySchedule.of(TEN_HOURS, List.of(-1))).isInstanceOf(InvalidScheduleException.class);
        assertThatThrownBy(() -> WeeklySchedule.of(TEN_HOURS, List.of(10_080)))
                .isInstanceOf(InvalidScheduleException.class);
        assertThatThrownBy(() -> WeeklySchedule.of(TEN_HOURS, Arrays.asList(0, null)))
                .isInstanceOf(InvalidScheduleException.class);
        assertThat(WeeklySchedule.of(TEN_HOURS, List.of(10_079)).departures()).containsExactly(10_079);
    }

    @Test
    void theWeeklyBudgetOf6aStillApplies() {
        // 600-minute blocks: at most 16 a week. 17 is too many, whatever the times.
        List<Integer> seventeen = IntStream.range(0, 17).map(i -> i * 590).boxed().toList();
        assertThatThrownBy(() -> WeeklySchedule.of(TEN_HOURS, seventeen))
                .isInstanceOf(WeeklyHoursExceededException.class)
                .hasFieldOrPropertyWithValue("code", "fleet.weekly_hours_exceeded");
        assertThatThrownBy(() -> WeeklySchedule.of(new RoundTrip(10_081), List.of(0)))
                .as("a round trip longer than the week never fits")
                .isInstanceOf(WeeklyHoursExceededException.class);
        assertThatThrownBy(() -> WeeklySchedule.backToBack(TEN_HOURS, 0))
                .isInstanceOf(WeeklyHoursExceededException.class);
        assertThatThrownBy(() -> WeeklySchedule.backToBack(TEN_HOURS, 17))
                .isInstanceOf(WeeklyHoursExceededException.class);
    }

    @Test
    void backToBackStartsMondayAtMidnight() {
        RoundTrip rt = new RoundTrip(202);
        WeeklySchedule week = WeeklySchedule.backToBack(rt, 49);

        assertThat(week.departures()).hasSize(49).startsWith(0, 202, 404).endsWith(48 * 202);
        assertThat(week.rotations()).isEqualTo(rt.maxWeeklyRotations());
        assertThat(week.weeklyMinutes()).isEqualTo(9_898);
    }

    @Test
    void utilisationIsTheShareOfTheWeekFlown() {
        // 49 × 202 = 9,898 of 10,080 minutes = 98.19 %.
        assertThat(WeeklySchedule.backToBack(new RoundTrip(202), 49).utilisationBasisPoints()).isEqualTo(9_819);
        assertThat(WeeklySchedule.of(TEN_HOURS, List.of(0)).utilisationBasisPoints()).isEqualTo(595);
        // The times do not matter, only how many blocks.
        assertThat(WeeklySchedule.of(TEN_HOURS, List.of(540, 5000, SUNDAY_2300)).utilisationBasisPoints())
                .isEqualTo(WeeklySchedule.backToBack(TEN_HOURS, 3).utilisationBasisPoints());
    }

    @Test
    void theDeparturesCannotBeChangedFromOutside() {
        WeeklySchedule week = WeeklySchedule.of(TEN_HOURS, new java.util.ArrayList<>(List.of(0)));
        assertThatThrownBy(() -> week.departures().add(5000)).isInstanceOf(UnsupportedOperationException.class);
    }
}
