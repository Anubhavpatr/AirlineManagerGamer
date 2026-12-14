package com.airlinemanager.operations.application.port.in;

/** Keeps the {@code loan_charge} replica from banking's loan events (round 9 brief, B1). */
public interface ReplicateLoanChargesUseCase {

    enum Outcome { INSERTED, UPDATED, NO_CHANGE, DUPLICATE_EVENT }

    Outcome loanEvent(LoanEventFact fact);
}
