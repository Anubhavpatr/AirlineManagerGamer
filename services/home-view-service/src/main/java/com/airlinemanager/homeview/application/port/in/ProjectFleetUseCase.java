package com.airlinemanager.homeview.application.port.in;

/**
 * Projects Fleet context aircraft events into the Home screen's fleet counters. Each event changes
 * the counters at most once (inbox); stale events are ignored; counters never go below 0.
 */
public interface ProjectFleetUseCase {

    /** +1 aircraft, +1 unassigned. */
    ProjectionOutcome aircraftDelivered(FleetEventFact fact);

    /** -1 unassigned. */
    ProjectionOutcome aircraftAssigned(FleetEventFact fact);

    /** +1 unassigned. */
    ProjectionOutcome aircraftUnassigned(FleetEventFact fact);
}
