package com.airlinemanager.homeview.application.port.in;

/**
 * Projects Fleet context aircraft events into the Home screen's fleet counters. Each event changes
 * the counters at most once (inbox); stale events are ignored; counters never go below 0.
 */
public interface ProjectFleetUseCase {

    /** +1 on order (ADR 0020). */
    ProjectionOutcome aircraftDeliveryScheduled(FleetEventFact fact);

    /** +1 aircraft, +1 unassigned, −1 on order (never below 0). */
    ProjectionOutcome aircraftDelivered(FleetEventFact fact);

    /** −1 aircraft, −1 unassigned (only an unassigned aircraft can be sold, ADR 0020). */
    ProjectionOutcome aircraftSold(FleetEventFact fact);

    /** -1 unassigned. */
    ProjectionOutcome aircraftAssigned(FleetEventFact fact);

    /** +1 unassigned. */
    ProjectionOutcome aircraftUnassigned(FleetEventFact fact);
}
