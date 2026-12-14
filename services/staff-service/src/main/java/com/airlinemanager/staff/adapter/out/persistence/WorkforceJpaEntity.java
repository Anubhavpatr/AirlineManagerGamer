package com.airlinemanager.staff.adapter.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/** JPA mapping of {@code workforce} (round 12, V2: levels and level wages). No {@code @Version} (ADR 0001). */
@Entity
@Table(name = "workforce")
class WorkforceJpaEntity {

    @Id
    @Column(name = "player_id")
    private UUID playerId;

    @Column(name = "hub_jobs", nullable = false)
    private int hubJobs;

    @Column(name = "route_jobs", nullable = false)
    private int routeJobs;

    @Column(name = "aircraft_jobs", nullable = false)
    private int aircraftJobs;

    @Column(name = "permanent_workers", nullable = false)
    private int permanentWorkers;

    @Column(name = "agency_wage", nullable = false)
    private long agencyWage;

    @Column(name = "permanent_wage", nullable = false)
    private long permanentWage;

    @Column(name = "hiring_cost", nullable = false)
    private long hiringCost;

    @Column(name = "daily_payroll", nullable = false)
    private long dailyPayroll;

    @Column(name = "recruits", nullable = false)
    private int recruits;

    @Column(name = "entry_ground", nullable = false)
    private int entryGround;

    @Column(name = "entry_cabin", nullable = false)
    private int entryCabin;

    @Column(name = "entry_commercial", nullable = false)
    private int entryCommercial;

    @Column(name = "entry_technical", nullable = false)
    private int entryTechnical;

    @Column(name = "professional_ground", nullable = false)
    private int professionalGround;

    @Column(name = "professional_cabin", nullable = false)
    private int professionalCabin;

    @Column(name = "professional_commercial", nullable = false)
    private int professionalCommercial;

    @Column(name = "professional_technical", nullable = false)
    private int professionalTechnical;

    @Column(name = "managers", nullable = false)
    private int managers;

    @Column(name = "entry_wage", nullable = false)
    private long entryWage;

    @Column(name = "professional_wage", nullable = false)
    private long professionalWage;

    @Column(name = "manager_wage", nullable = false)
    private long managerWage;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected WorkforceJpaEntity() {
    }

    WorkforceJpaEntity(UUID playerId) {
        this.playerId = playerId;
    }

    @SuppressWarnings("java:S107")
    void apply(int hubJobs, int routeJobs, int aircraftJobs, int permanentWorkers, long agencyWage, long permanentWage,
               long hiringCost, long dailyPayroll, Instant updatedAt) {
        this.hubJobs = hubJobs;
        this.routeJobs = routeJobs;
        this.aircraftJobs = aircraftJobs;
        this.permanentWorkers = permanentWorkers;
        this.agencyWage = agencyWage;
        this.permanentWage = permanentWage;
        this.hiringCost = hiringCost;
        this.dailyPayroll = dailyPayroll;
        this.updatedAt = updatedAt;
    }

    /** Round 12: the levels ({@code entry} and {@code professional} in area order GROUND, CABIN, COMMERCIAL, TECHNICAL). */
    void applyLevels(int recruits, int[] entry, int[] professional, int managers) {
        this.recruits = recruits;
        this.entryGround = entry[0];
        this.entryCabin = entry[1];
        this.entryCommercial = entry[2];
        this.entryTechnical = entry[3];
        this.professionalGround = professional[0];
        this.professionalCabin = professional[1];
        this.professionalCommercial = professional[2];
        this.professionalTechnical = professional[3];
        this.managers = managers;
    }

    /** Round 12: the level wages the daily payroll was computed with. */
    void applyLevelWages(long entryWage, long professionalWage, long managerWage) {
        this.entryWage = entryWage;
        this.professionalWage = professionalWage;
        this.managerWage = managerWage;
    }

    UUID getPlayerId() { return playerId; }
    int getHubJobs() { return hubJobs; }
    int getRouteJobs() { return routeJobs; }
    int getAircraftJobs() { return aircraftJobs; }
    int getPermanentWorkers() { return permanentWorkers; }
    long getAgencyWage() { return agencyWage; }
    long getPermanentWage() { return permanentWage; }
    long getHiringCost() { return hiringCost; }
    long getDailyPayroll() { return dailyPayroll; }
    int getRecruits() { return recruits; }
    int[] getEntry() { return new int[]{entryGround, entryCabin, entryCommercial, entryTechnical}; }
    int[] getProfessional() {
        return new int[]{professionalGround, professionalCabin, professionalCommercial, professionalTechnical};
    }
    int getManagers() { return managers; }
    long getEntryWage() { return entryWage; }
    long getProfessionalWage() { return professionalWage; }
    long getManagerWage() { return managerWage; }
}
