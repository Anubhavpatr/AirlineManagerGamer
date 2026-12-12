package com.airlinemanager.operations.application.port.in;

/**
 * Keeps the flown-aircraft segments from {@code fleet.aircraft.events.v1}: an assignment opens a
 * segment (closing any open one of the aircraft first), an unassignment closes it. A schedule change
 * arrives as Unassigned then Assigned. Idempotent (inbox and state).
 */
public interface ReplicateFlownAircraftUseCase {

    Outcome aircraftAssigned(AircraftAssignedFact fact);

    Outcome aircraftUnassigned(AircraftUnassignedFact fact);

    enum Outcome {
        /** A segment was opened. */
        OPENED,
        /** An open segment was closed and a new one opened (an Unassigned went missing). */
        REOPENED,
        /** The open segment was closed. */
        CLOSED,
        /** The event lacks the supply fields: no segment opened (an open one was closed). */
        SKIPPED_INCOMPLETE,
        /** No open segment to close. */
        NOTHING_OPEN,
        DUPLICATE_EVENT
    }
}
