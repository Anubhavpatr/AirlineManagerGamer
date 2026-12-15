package com.airlinemanager.cargo.application.port.in;

/** Which freighter flies which route when, from the Fleet context's assignments. */
public interface ReplicateFreightersUseCase {

    Outcome freighterAssigned(FreighterAssignedFact fact);

    Outcome aircraftUnassigned(AircraftUnassignedFact fact);

    /** {@code REOPENED}: the aircraft's open segment was closed first. {@code NOTHING_OPEN}: not a freighter's. */
    enum Outcome { OPENED, REOPENED, CLOSED, NOTHING_OPEN, DUPLICATE_EVENT }
}
