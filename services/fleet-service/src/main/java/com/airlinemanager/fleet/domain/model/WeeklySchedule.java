package com.airlinemanager.fleet.domain.model;

import com.airlinemanager.domaincore.Preconditions;
import com.airlinemanager.fleet.domain.exception.InvalidScheduleException;
import com.airlinemanager.fleet.domain.exception.ScheduleOverlapException;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * The weekly calendar of an assigned aircraft (ADR 0021). The week has {@value #WEEK_MINUTES} game
 * minutes from Monday 00:00. Each departure is a minute of the week and starts a block of
 * {@code roundTrip} minutes. Blocks never overlap, checked modulo the week: the last block of
 * Sunday may run into Monday, but not into Monday's first block. There is at least one departure.
 * The number of departures is the aircraft's weekly rotation count, so the 6a weekly budget and
 * wear apply unchanged.
 *
 * @param departures sorted ascending, without duplicates, each in {@code 0..10079}
 */
public record WeeklySchedule(RoundTrip roundTrip, List<Integer> departures) {

    public static final int WEEK_MINUTES = (int) RoundTrip.WEEK_MINUTES;
    private static final long BASIS_POINTS = 10_000;

    /** Restores a valid schedule; any rule broken is an error with the schedule's own codes. */
    public WeeklySchedule {
        Preconditions.requireNonNull(roundTrip, InvalidScheduleException.CODE, "roundTrip is required");
        departures = validated(roundTrip, departures);
    }

    /**
     * A schedule with {@code departures} in any order.
     *
     * @throws InvalidScheduleException                                               no departure, a null or a minute outside the week
     * @throws com.airlinemanager.fleet.domain.exception.WeeklyHoursExceededException more blocks than fit a week
     * @throws ScheduleOverlapException                                               two blocks overlap (also across Sunday to Monday)
     */
    public static WeeklySchedule of(RoundTrip roundTrip, Collection<Integer> departures) {
        return new WeeklySchedule(roundTrip, departures == null ? null : new ArrayList<>(departures));
    }

    /**
     * {@code rotations} blocks back to back from Monday 00:00, at {@code i × roundTrip}: how the
     * rotation-count assignment and the V6 back-fill place a week.
     *
     * @throws com.airlinemanager.fleet.domain.exception.WeeklyHoursExceededException fewer than 1, or more than fit a week
     */
    public static WeeklySchedule backToBack(RoundTrip roundTrip, int rotations) {
        Preconditions.requireNonNull(roundTrip, InvalidScheduleException.CODE, "roundTrip is required");
        roundTrip.requireWeeklyBudget(rotations);
        List<Integer> departures = new ArrayList<>(rotations);
        for (int i = 0; i < rotations; i++) {
            departures.add((int) (i * roundTrip.minutes()));
        }
        return new WeeklySchedule(roundTrip, departures);
    }

    private static List<Integer> validated(RoundTrip roundTrip, List<Integer> departures) {
        if (departures == null || departures.isEmpty()) {
            throw new InvalidScheduleException("A schedule has at least one departure");
        }
        for (Integer minute : departures) {
            if (minute == null || minute < 0 || minute >= WEEK_MINUTES) {
                throw new InvalidScheduleException("A departure is a minute of the week, 0 to " + (WEEK_MINUTES - 1)
                        + "; got " + minute);
            }
        }
        roundTrip.requireWeeklyBudget(departures.size());
        List<Integer> sorted = departures.stream().sorted().toList();
        long length = roundTrip.minutes();
        for (int i = 0; i < sorted.size(); i++) {
            int start = sorted.get(i);
            // The next block, the first one again in the next week for the last block (wrap-around).
            long next = i + 1 < sorted.size() ? sorted.get(i + 1) : sorted.get(0) + (long) WEEK_MINUTES;
            if (next - start < length) {
                throw new ScheduleOverlapException("The block departing at " + label(start) + " lasts " + length
                        + " minutes and overlaps the departure at " + label((int) (next % WEEK_MINUTES)));
            }
        }
        return sorted;
    }

    /** Number of departures: the weekly rotation count. */
    public int rotations() {
        return departures.size();
    }

    /** Game minutes flown per week. */
    public long weeklyMinutes() {
        return rotations() * roundTrip.minutes();
    }

    /** {@code floor(rotations × roundTrip × 10,000 / 10,080)}: 10,000 is a full week. */
    public long utilisationBasisPoints() {
        return weeklyMinutes() * BASIS_POINTS / WEEK_MINUTES;
    }

    /** {@code "Mon 00:00"} style, for messages only. */
    private static String label(int minuteOfWeek) {
        String[] days = {"Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"};
        int day = minuteOfWeek / (24 * 60);
        int ofDay = minuteOfWeek % (24 * 60);
        return "%s %02d:%02d".formatted(days[day], ofDay / 60, ofDay % 60);
    }
}
