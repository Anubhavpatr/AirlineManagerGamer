package com.airlinemanager.staff.domain.model;

import com.airlinemanager.domaincore.Preconditions;

/**
 * Managers (round 12 brief T-e; source: one per block of employees, a saving per covered employee, dearer past the
 * ratio; numbers ours). One manager covers {@value #COVER_PER_MANAGER} non-manager permanent workers:
 * {@code covered = min(permanent − managers, managers × 40)}; each covered worker costs {@value #SAVING_PER_COVERED}
 * CASH less per game day; past the ratio ({@code permanent − managers > managers × 40} with at least one manager)
 * every manager costs {@value #SURCHARGE_PER_MANAGER} more.
 */
public final class ManagerRules {

    public static final int COVER_PER_MANAGER = 40;
    public static final long SAVING_PER_COVERED = 6;
    public static final long SURCHARGE_PER_MANAGER = 40;

    private ManagerRules() {
    }

    /** {@code min(permanent − managers, managers × 40)}. */
    public static int covered(StaffLevels levels) {
        Preconditions.requireNonNull(levels, StaffLevels.INVALID, "levels are required");
        return Math.min(levels.nonManagers(), Math.multiplyExact(levels.managers(), COVER_PER_MANAGER));
    }

    /** At least one manager and more non-managers than the managers cover. */
    public static boolean overRatio(StaffLevels levels) {
        Preconditions.requireNonNull(levels, StaffLevels.INVALID, "levels are required");
        return levels.managers() >= 1
                && levels.nonManagers() > Math.multiplyExact(levels.managers(), COVER_PER_MANAGER);
    }

    /** {@code covered × 6}: what the coverage saves per game day. */
    public static long savingPerDay(StaffLevels levels) {
        return Math.multiplyExact(covered(levels), SAVING_PER_COVERED);
    }

    /** {@code managers × 40} past the ratio, else 0. */
    public static long surchargePerDay(StaffLevels levels) {
        return overRatio(levels) ? Math.multiplyExact(levels.managers(), SURCHARGE_PER_MANAGER) : 0;
    }
}
