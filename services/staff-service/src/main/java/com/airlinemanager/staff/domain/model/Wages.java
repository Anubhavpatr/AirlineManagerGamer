package com.airlinemanager.staff.domain.model;

import com.airlinemanager.domaincore.Preconditions;

/**
 * Wages per worker and game day and the one-off hiring cost per worker, in whole CASH (round 10 brief, A; ours:
 * agency {@value #DEFAULT_AGENCY}, permanent {@value #DEFAULT_PERMANENT}, hiring {@value #DEFAULT_HIRING_COST}).
 */
public record Wages(long agencyPerDay, long permanentPerDay, long hiringCost) {

    public static final String INVALID = "staff.invalid_wages";
    public static final long DEFAULT_AGENCY = 120;
    public static final long DEFAULT_PERMANENT = 60;
    public static final long DEFAULT_HIRING_COST = 300;

    public Wages {
        Preconditions.require(agencyPerDay > 0 && permanentPerDay > 0 && hiringCost > 0, INVALID,
                "wages and the hiring cost are positive");
    }

    public static Wages defaults() {
        return new Wages(DEFAULT_AGENCY, DEFAULT_PERMANENT, DEFAULT_HIRING_COST);
    }

    /** {@code agency × agencyPerDay + permanent × permanentPerDay}. */
    public long dailyPayroll(int agency, int permanent) {
        return Math.addExact(Math.multiplyExact(agency, agencyPerDay), Math.multiplyExact(permanent, permanentPerDay));
    }

    /** {@code workers × hiringCost}. */
    public long hiringCost(int workers) {
        return Math.multiplyExact(workers, hiringCost);
    }

    /** The same pay per day (the hiring cost does not change the payroll). */
    public boolean samePayAs(Wages other) {
        return other != null && agencyPerDay == other.agencyPerDay && permanentPerDay == other.permanentPerDay;
    }
}
