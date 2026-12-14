package com.airlinemanager.operations.application.port.in;

/** Keeps the {@code payroll_rate} replica from staff's {@code WorkforceChanged} (round 10 brief, B1). */
public interface ReplicatePayrollRateUseCase {

    enum Outcome { INSERTED, UPDATED, NO_CHANGE, DUPLICATE_EVENT }

    Outcome workforceChanged(PayrollRateFact fact);
}
