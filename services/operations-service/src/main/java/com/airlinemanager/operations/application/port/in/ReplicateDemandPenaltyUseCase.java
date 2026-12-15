package com.airlinemanager.operations.application.port.in;

/** Keeps the {@code cargo_demand_penalty_history} replica from {@code cargo.CargoServicesChanged} (round 13, U-d). */
public interface ReplicateDemandPenaltyUseCase {

    enum Outcome { INSERTED, UPDATED, STALE_EVENT, DUPLICATE_EVENT }

    Outcome cargoServicesChanged(DemandPenaltyFact fact);
}
