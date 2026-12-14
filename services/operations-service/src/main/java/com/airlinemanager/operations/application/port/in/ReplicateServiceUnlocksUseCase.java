package com.airlinemanager.operations.application.port.in;

/** Replicates {@code SERVICE_UNLOCK} effects into {@code service_unlock} (round 11 brief S-c). */
public interface ReplicateServiceUnlocksUseCase {

    enum Outcome { APPLIED, NO_CHANGE, DUPLICATE_EVENT }

    Outcome researchCompleted(ServiceUnlockFact fact);
}
