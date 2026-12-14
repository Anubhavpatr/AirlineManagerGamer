package com.airlinemanager.operations.application.port.in;

/** Keeps the {@code characteristic_allocation} replica (round 9 brief, B4). */
public interface ReplicateAllocationsUseCase {

    enum Outcome { APPLIED, NO_CHANGE, DUPLICATE_EVENT }

    Outcome pointsAllocated(CharacteristicAllocatedFact fact);
}
