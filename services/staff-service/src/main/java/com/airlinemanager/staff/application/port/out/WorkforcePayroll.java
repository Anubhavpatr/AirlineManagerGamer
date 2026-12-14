package com.airlinemanager.staff.application.port.out;

import com.airlinemanager.staff.domain.model.PlayerId;

/** The stored daily payroll of a player's workforce, read without a lock by the payroll job. */
public interface WorkforcePayroll {

    /** {@code workforce.daily_payroll} as stored now; 0 without a workforce. */
    long dailyPayroll(PlayerId playerId);
}
