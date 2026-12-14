package com.airlinemanager.staff.domain.model;

import com.airlinemanager.domaincore.Preconditions;

/**
 * Jobs per asset (round 10 brief, A; source: every asset brings staff, bigger aircraft more; numbers ours).
 * Hub {@value #HUB_JOBS}; route {@code 6 + floor(distanceKm / 1,500)}; aircraft {@code 3 + ceil(cabinUnits / 30)}
 * with {@code cabinUnits = economy + 2 × business + 3 × first}.
 */
public final class JobRules {

    public static final String INVALID = "staff.invalid_asset";
    public static final int HUB_JOBS = 25;
    public static final int ROUTE_BASE_JOBS = 6;
    public static final long ROUTE_KM_PER_JOB = 1_500;
    public static final int AIRCRAFT_BASE_JOBS = 3;
    public static final long CABIN_UNITS_PER_JOB = 30;

    private JobRules() {
    }

    public static int hubJobs() {
        return HUB_JOBS;
    }

    /** {@code 6 + floor(distanceKm / 1,500)}. */
    public static int routeJobs(long distanceKm) {
        Preconditions.require(distanceKm >= 0, INVALID, "distanceKm must not be negative");
        return Math.toIntExact(ROUTE_BASE_JOBS + distanceKm / ROUTE_KM_PER_JOB);
    }

    /** {@code economy + 2 × business + 3 × first}. */
    public static long cabinUnits(int economy, int business, int first) {
        Preconditions.require(economy >= 0 && business >= 0 && first >= 0, INVALID, "seats must not be negative");
        return economy + 2L * business + 3L * first;
    }

    /** {@code 3 + ceil(cabinUnits / 30)}. */
    public static int aircraftJobs(int economy, int business, int first) {
        return Math.toIntExact(AIRCRAFT_BASE_JOBS + Math.ceilDiv(cabinUnits(economy, business, first),
                CABIN_UNITS_PER_JOB));
    }
}
