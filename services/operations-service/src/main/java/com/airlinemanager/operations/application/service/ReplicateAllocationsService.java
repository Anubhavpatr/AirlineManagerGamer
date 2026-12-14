package com.airlinemanager.operations.application.service;

import com.airlinemanager.operations.application.port.in.CharacteristicAllocatedFact;
import com.airlinemanager.operations.application.port.in.ReplicateAllocationsUseCase;
import com.airlinemanager.operations.application.port.out.CharacteristicAllocations;
import com.airlinemanager.operations.application.port.out.ProcessedEvents;
import org.springframework.transaction.annotation.Transactional;

/**
 * Applies one {@code CharacteristicPointsAllocated} to {@code characteristic_allocation} in one transaction with
 * the inbox row (round 9 brief, B4). Lock order: inbox PK, then one conditional upsert (the larger total wins),
 * so redeliveries and reordering never lower a total.
 */
public class ReplicateAllocationsService implements ReplicateAllocationsUseCase {

    private final CharacteristicAllocations allocations;
    private final ProcessedEvents processedEvents;

    public ReplicateAllocationsService(CharacteristicAllocations allocations, ProcessedEvents processedEvents) {
        this.allocations = allocations;
        this.processedEvents = processedEvents;
    }

    @Override
    @Transactional
    public Outcome pointsAllocated(CharacteristicAllocatedFact f) {
        if (!processedEvents.markProcessed(f.eventId())) {
            return Outcome.DUPLICATE_EVENT;
        }
        return allocations.raise(f.playerId(), f.characteristic(), Math.max(0, f.total()), f.allocatedAt())
                ? Outcome.APPLIED : Outcome.NO_CHANGE;
    }
}
