package com.airlinemanager.fleet.application.port.in;

import com.airlinemanager.fleet.domain.model.Aircraft;
import com.airlinemanager.fleet.domain.model.AircraftId;
import com.airlinemanager.fleet.domain.model.AircraftStatus;
import com.airlinemanager.fleet.domain.model.Assignment;
import com.airlinemanager.fleet.domain.model.CabinLayout;
import com.airlinemanager.fleet.domain.model.CancelReason;
import com.airlinemanager.fleet.domain.model.CheckType;
import com.airlinemanager.fleet.domain.model.GameClock;
import com.airlinemanager.fleet.domain.model.RouteId;

import java.time.Instant;
import java.util.List;

/**
 * Read view of an aircraft, with wear and age band computed at {@code now}.
 *
 * @param assignment  {@code null} when not assigned
 * @param pendingCheck {@code null} unless a check waits for payment
 * @param price        purchase price, whole CASH units
 * @param deliveryDueAt when an aircraft {@code IN_DELIVERY} arrives; {@code null} in every other state (ADR 0020)
 * @param departures   sorted minutes of the week; empty when not assigned (ADR 0021)
 * @param roundTripMinutes {@code null} when not assigned
 * @param utilisationBasisPoints share of the week flown, 10,000 = 100 %; 0 when not assigned
 * @param cargoTonnes  a freighter's capacity, 0 for a passenger aircraft (round 13, ADR 0045)
 */
public record AircraftView(AircraftId aircraftId, String modelId, String modelName, String registration,
                           AircraftStatus status, CabinLayout cabin, int wearPercent, int ageBand,
                           AssignmentView assignment, CheckType pendingCheck, long price, Instant orderedAt,
                           Instant deliveredAt, String cancelReason, Instant deliveryDueAt,
                           List<Integer> departures, Long roundTripMinutes, long utilisationBasisPoints,
                           int cargoTonnes) {

    /** A passenger aircraft. */
    public AircraftView(AircraftId aircraftId, String modelId, String modelName, String registration,
                        AircraftStatus status, CabinLayout cabin, int wearPercent, int ageBand,
                        AssignmentView assignment, CheckType pendingCheck, long price, Instant orderedAt,
                        Instant deliveredAt, String cancelReason, Instant deliveryDueAt,
                        List<Integer> departures, Long roundTripMinutes, long utilisationBasisPoints) {
        this(aircraftId, modelId, modelName, registration, status, cabin, wearPercent, ageBand, assignment, pendingCheck,
                price, orderedAt, deliveredAt, cancelReason, deliveryDueAt, departures, roundTripMinutes,
                utilisationBasisPoints, 0);
    }

    public record AssignmentView(RouteId routeId, int weeklyRotations) {
    }

    public static AircraftView of(Aircraft a, GameClock clock, Instant now) {
        return new AircraftView(a.id(), a.model().modelId().code(), a.model().name(), a.registration().value(),
                a.status(), a.cabin(), a.wearPercent(clock, now), a.ageBand(clock, now),
                a.assignment().map(x -> new AssignmentView(x.routeId(), x.weeklyRotations())).orElse(null),
                a.pendingCheck().orElse(null), a.price().amount(), a.orderedAt(), a.deliveredAt().orElse(null),
                a.cancelReason().map(CancelReason::code).orElse(null), a.deliveryDueAt().orElse(null),
                a.assignment().map(Assignment::departures).orElse(List.of()),
                a.assignment().map(x -> x.roundTrip().minutes()).orElse(null),
                a.assignment().map(x -> x.schedule().utilisationBasisPoints()).orElse(0L),
                a.model().cargoTonnes());
    }
}
