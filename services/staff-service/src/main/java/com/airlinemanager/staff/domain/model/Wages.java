package com.airlinemanager.staff.domain.model;

import com.airlinemanager.domaincore.Preconditions;

/**
 * Wages per worker and game day and the one-off hiring cost per worker, in whole CASH (round 10 brief, A; ours:
 * agency {@value #DEFAULT_AGENCY}, permanent {@value #DEFAULT_PERMANENT}, hiring {@value #DEFAULT_HIRING_COST}).
 * Round 12 (brief T-a, ours): {@code permanentPerDay} is the recruit wage; entry {@value #DEFAULT_ENTRY},
 * professional {@value #DEFAULT_PROFESSIONAL}, manager {@value #DEFAULT_MANAGER}.
 * Round 13 (brief U-e): {@code coverPerManager}, the workers one manager covers, {@value ManagerRules#COVER_PER_MANAGER}
 * plus the player's research bonus.
 */
public record Wages(long agencyPerDay, long permanentPerDay, long hiringCost, long entryPerDay,
                    long professionalPerDay, long managerPerDay, int coverPerManager) {

    public static final String INVALID = "staff.invalid_wages";
    public static final long DEFAULT_AGENCY = 120;
    public static final long DEFAULT_PERMANENT = 60;
    public static final long DEFAULT_HIRING_COST = 300;
    public static final long DEFAULT_ENTRY = 70;
    public static final long DEFAULT_PROFESSIONAL = 85;
    public static final long DEFAULT_MANAGER = 160;

    public Wages {
        Preconditions.require(agencyPerDay > 0 && permanentPerDay > 0 && hiringCost > 0 && entryPerDay > 0
                && professionalPerDay > 0 && managerPerDay > 0, INVALID, "wages and the hiring cost are positive");
        Preconditions.require(coverPerManager > 0, INVALID, "coverPerManager is positive");
    }

    /** Round 12's six values, with the cover of a player without research perks. */
    public Wages(long agencyPerDay, long permanentPerDay, long hiringCost, long entryPerDay, long professionalPerDay,
                 long managerPerDay) {
        this(agencyPerDay, permanentPerDay, hiringCost, entryPerDay, professionalPerDay, managerPerDay,
                ManagerRules.COVER_PER_MANAGER);
    }

    /** Round 10's three values; the level wages take their defaults. */
    public Wages(long agencyPerDay, long permanentPerDay, long hiringCost) {
        this(agencyPerDay, permanentPerDay, hiringCost, DEFAULT_ENTRY, DEFAULT_PROFESSIONAL, DEFAULT_MANAGER);
    }

    public static Wages defaults() {
        return new Wages(DEFAULT_AGENCY, DEFAULT_PERMANENT, DEFAULT_HIRING_COST, DEFAULT_ENTRY, DEFAULT_PROFESSIONAL,
                DEFAULT_MANAGER);
    }

    /** The recruit wage (round 10's permanent wage). */
    public long recruitPerDay() {
        return permanentPerDay;
    }

    /** Round 10: {@code agency × agencyPerDay + permanent × permanentPerDay} (all permanent workers recruits). */
    public long dailyPayroll(int agency, int permanent) {
        return dailyPayroll(agency, StaffLevels.recruitsOnly(permanent));
    }

    /**
     * Round 12 (brief T-e): {@code agency × agency + recruits × recruit + entry × entry + professionals × professional
     * + managers × (manager + 40 if over the ratio) − covered × 6}, never below 0.
     */
    public long dailyPayroll(int agency, StaffLevels levels) {
        Preconditions.require(agency >= 0, INVALID, "agency must not be negative");
        Preconditions.requireNonNull(levels, INVALID, "levels are required");
        long managerWage = managerPerDay + (ManagerRules.overRatio(levels, coverPerManager) ? ManagerRules.SURCHARGE_PER_MANAGER : 0);
        long gross = Math.multiplyExact(agency, agencyPerDay);
        gross = Math.addExact(gross, Math.multiplyExact(levels.recruits(), permanentPerDay));
        gross = Math.addExact(gross, Math.multiplyExact(levels.totalEntry(), entryPerDay));
        gross = Math.addExact(gross, Math.multiplyExact(levels.totalProfessional(), professionalPerDay));
        gross = Math.addExact(gross, Math.multiplyExact(levels.managers(), managerWage));
        return Math.max(0, gross - ManagerRules.savingPerDay(levels, coverPerManager));
    }

    /** {@code workers × hiringCost}. */
    public long hiringCost(int workers) {
        return Math.multiplyExact(workers, hiringCost);
    }

    /**
     * The same pay per day. The hiring cost does not change the payroll; the cover is not compared (it is not stored
     * with the workforce): it only matters when it changes the daily payroll itself.
     */
    public boolean samePayAs(Wages other) {
        return other != null && agencyPerDay == other.agencyPerDay && permanentPerDay == other.permanentPerDay
                && entryPerDay == other.entryPerDay && professionalPerDay == other.professionalPerDay
                && managerPerDay == other.managerPerDay;
    }
}
