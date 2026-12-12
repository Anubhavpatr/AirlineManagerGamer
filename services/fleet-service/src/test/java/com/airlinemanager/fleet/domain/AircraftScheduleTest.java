package com.airlinemanager.fleet.domain;

import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.fleet.domain.event.AircraftAssigned;
import com.airlinemanager.fleet.domain.event.AircraftUnassigned;
import com.airlinemanager.fleet.domain.exception.AircraftNotInServiceException;
import com.airlinemanager.fleet.domain.exception.AircraftWornOutException;
import com.airlinemanager.fleet.domain.exception.InvalidScheduleException;
import com.airlinemanager.fleet.domain.exception.OutOfRangeException;
import com.airlinemanager.fleet.domain.exception.RouteNotActiveException;
import com.airlinemanager.fleet.domain.exception.ScheduleOverlapException;
import com.airlinemanager.fleet.domain.exception.WeeklyHoursExceededException;
import com.airlinemanager.fleet.domain.model.Aircraft;
import com.airlinemanager.fleet.domain.model.Assignment;
import com.airlinemanager.fleet.domain.model.OwnedRoute;
import com.airlinemanager.fleet.domain.model.RequestId;
import com.airlinemanager.fleet.domain.model.UnassignReason;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.stream.IntStream;

import static com.airlinemanager.fleet.domain.Fixtures.CLOCK;
import static com.airlinemanager.fleet.domain.Fixtures.OTHER_PLAYER;
import static com.airlinemanager.fleet.domain.Fixtures.SMALL;
import static com.airlinemanager.fleet.domain.Fixtures.T0;
import static com.airlinemanager.fleet.domain.Fixtures.delivered;
import static com.airlinemanager.fleet.domain.Fixtures.ordered;
import static com.airlinemanager.fleet.domain.Fixtures.route;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** {@link Aircraft#reschedule} and the derived rotation count (ADR 0021). SMALL on 350 km: 202-minute blocks. */
class AircraftScheduleTest {

    static final int RT = 202;

    @Test
    void scheduleAssignsWithDerivedRotations() {
        Aircraft aircraft = delivered(SMALL);
        OwnedRoute route = route(350, 8, 8);

        assertThat(aircraft.reschedule(route, List.of(9000, 0, 1440), CLOCK, T0)).isTrue();

        Assignment assignment = aircraft.assignment().orElseThrow();
        assertThat(assignment.routeId()).isEqualTo(route.id());
        assertThat(assignment.roundTrip().minutes()).isEqualTo(RT);
        assertThat(assignment.departures()).containsExactly(0, 1440, 9000);
        assertThat(assignment.weeklyRotations()).isEqualTo(3);
        assertThat(assignment.weeklyMinutes()).isEqualTo(3 * RT);
        assertThat(aircraft.pullDomainEvents()).singleElement().isInstanceOfSatisfying(AircraftAssigned.class, e -> {
            assertThat(e.routeId()).isEqualTo(route.id());
            assertThat(e.weeklyRotations()).isEqualTo(3);
            assertThat(e.departures()).containsExactly(0, 1440, 9000);
            // ADR 0023: everything Operations needs to fly it.
            assertThat(e.cabin()).isEqualTo(aircraft.cabin());
            assertThat(e.cruiseKmh()).isEqualTo(SMALL.cruiseKmh());
            assertThat(e.roundTripMinutes()).isEqualTo(RT);
            assertThat(e.distanceKm()).isEqualTo(350);
        });
    }

    @Test
    void assignmentByCountPlacesTheRotationsBackToBack() {
        Aircraft aircraft = delivered(SMALL);
        OwnedRoute route = route(350, 8, 8);

        aircraft.assignTo(route, 3, CLOCK, T0);

        assertThat(aircraft.assignment().orElseThrow().departures()).containsExactly(0, RT, 2 * RT);
        assertThat(((AircraftAssigned) aircraft.pullDomainEvents().get(0)).departures())
                .containsExactly(0, RT, 2 * RT);
        // The same week sent as a schedule is no change.
        assertThat(aircraft.reschedule(route, List.of(2 * RT, RT, 0), CLOCK, T0.plusSeconds(1))).isFalse();
        assertThat(aircraft.pullDomainEvents()).isEmpty();
    }

    @Test
    void aScheduleChangeOnTheSameRouteIsAReassignment() {
        Aircraft aircraft = delivered(SMALL);
        OwnedRoute route = route(350, 8, 8);
        aircraft.reschedule(route, List.of(0, 1440), CLOCK, T0);
        aircraft.pullDomainEvents();

        // Same count, other times: still a change, published as a rotation change is.
        assertThat(aircraft.reschedule(route, List.of(60, 1500), CLOCK, T0.plusSeconds(10))).isTrue();

        List<DomainEvent> events = aircraft.pullDomainEvents();
        assertThat(events).extracting(e -> e.getClass().getSimpleName())
                .containsExactly("AircraftUnassigned", "AircraftAssigned");
        assertThat(((AircraftUnassigned) events.get(0)).reason()).isEqualTo(UnassignReason.PLAYER);
        assertThat(((AircraftUnassigned) events.get(0)).routeId()).isEqualTo(route.id());
        AircraftAssigned assigned = (AircraftAssigned) events.get(1);
        assertThat(assigned.weeklyRotations()).isEqualTo(2);
        assertThat(assigned.departures()).containsExactly(60, 1500);
        // The re-published Assigned carries the full round 7 fields again (ADR 0023).
        assertThat(assigned.cabin()).isEqualTo(aircraft.cabin());
        assertThat(assigned.cruiseKmh()).isEqualTo(SMALL.cruiseKmh());
        assertThat(assigned.roundTripMinutes()).isEqualTo(RT);
        assertThat(assigned.distanceKm()).isEqualTo(350);
        assertThat(assigned.occurredAt().truncatedTo(ChronoUnit.MICROS))
                .isAfter(events.get(0).occurredAt().truncatedTo(ChronoUnit.MICROS));

        // The old rotation-count assignment resets a hand-made week to back to back.
        assertThat(aircraft.assignTo(route, 2, CLOCK, T0.plusSeconds(20))).isTrue();
        assertThat(aircraft.assignment().orElseThrow().departures()).containsExactly(0, RT);
    }

    @Test
    void aScheduleRunsTheAssignmentChecksFirst() {
        assertThatThrownBy(() -> ordered(SMALL, RequestId.newId()).reschedule(route(350, 8, 8), List.of(0), CLOCK, T0))
                .isInstanceOf(AircraftNotInServiceException.class);
        Aircraft aircraft = delivered(SMALL);
        assertThatThrownBy(() -> aircraft.reschedule(route(OTHER_PLAYER, 350, 8, 8), List.of(0), CLOCK, T0))
                .isInstanceOf(RouteNotActiveException.class);
        assertThatThrownBy(() -> aircraft.reschedule(route(1601, 8, 8), List.of(0), CLOCK, T0))
                .isInstanceOf(OutOfRangeException.class);
        // The route is checked before the calendar.
        assertThatThrownBy(() -> aircraft.reschedule(route(1601, 8, 8), List.of(), CLOCK, T0))
                .isInstanceOf(OutOfRangeException.class);
        assertThat(aircraft.assignment()).isEmpty();
        assertThat(aircraft.pullDomainEvents()).isEmpty();
    }

    @Test
    void aBadCalendarChangesNothing() {
        Aircraft aircraft = delivered(SMALL);
        OwnedRoute route = route(350, 8, 8);
        aircraft.reschedule(route, List.of(0), CLOCK, T0);
        aircraft.pullDomainEvents();

        assertThatThrownBy(() -> aircraft.reschedule(route, List.of(0, RT - 1), CLOCK, T0))
                .isInstanceOf(ScheduleOverlapException.class);
        assertThatThrownBy(() -> aircraft.reschedule(route, List.of(0, 10_079), CLOCK, T0))
                .as("Sunday 23:59 wraps into Monday 00:00").isInstanceOf(ScheduleOverlapException.class);
        assertThatThrownBy(() -> aircraft.reschedule(route, List.of(), CLOCK, T0))
                .isInstanceOf(InvalidScheduleException.class);
        assertThatThrownBy(() -> aircraft.reschedule(route, List.of(10_080), CLOCK, T0))
                .isInstanceOf(InvalidScheduleException.class);
        List<Integer> fifty = IntStream.range(0, 50).map(i -> i * 200).boxed().toList();
        assertThatThrownBy(() -> aircraft.reschedule(route, fifty, CLOCK, T0))
                .isInstanceOf(WeeklyHoursExceededException.class);

        assertThat(aircraft.assignment().orElseThrow().departures()).containsExactly(0);
        assertThat(aircraft.pullDomainEvents()).isEmpty();
    }

    @Test
    void aWornOutAircraftCannotBeScheduled() {
        Aircraft aircraft = delivered(SMALL);
        aircraft.assignTo(route(350, 8, 8), 49, CLOCK, T0);
        // 49 × 202 min a week at 0.10 %/h ≈ 16.5 % a game week; 5 game weeks (840 real minutes) → 80 %+.
        Instant worn = T0.plus(Duration.ofMinutes(5 * 168));
        assertThat(aircraft.isWornOut(CLOCK, worn)).isTrue();
        assertThatThrownBy(() -> aircraft.reschedule(route(350, 8, 8), List.of(0), CLOCK, worn))
                .isInstanceOf(AircraftWornOutException.class);
    }

    @Test
    void wearDependsOnHowManyBlocksNotWhen() {
        OwnedRoute route = route(350, 8, 8);
        Aircraft backToBack = delivered(SMALL);
        backToBack.assignTo(route, 10, CLOCK, T0);
        Aircraft spread = delivered(SMALL);
        spread.reschedule(route, IntStream.range(0, 10).map(i -> i * 1000).boxed().toList(), CLOCK, T0);

        Instant aWeekLater = T0.plus(Duration.ofMinutes(168));
        assertThat(spread.wearBasisPoints(CLOCK, aWeekLater)).isEqualTo(backToBack.wearBasisPoints(CLOCK, aWeekLater))
                .isPositive();
    }

    @Test
    void unassignClearsTheWeek() {
        Aircraft aircraft = delivered(SMALL);
        aircraft.reschedule(route(350, 8, 8), List.of(0, 5000), CLOCK, T0);
        aircraft.unassign(UnassignReason.PLAYER, CLOCK, T0.plusSeconds(1));
        assertThat(aircraft.assignment()).isEmpty();
    }
}
