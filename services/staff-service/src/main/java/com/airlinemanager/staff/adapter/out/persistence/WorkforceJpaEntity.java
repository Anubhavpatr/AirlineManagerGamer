package com.airlinemanager.staff.adapter.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/** JPA mapping of {@code workforce}. No {@code @Version} (ADR 0001). */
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

    UUID getPlayerId() { return playerId; }
    int getHubJobs() { return hubJobs; }
    int getRouteJobs() { return routeJobs; }
    int getAircraftJobs() { return aircraftJobs; }
    int getPermanentWorkers() { return permanentWorkers; }
    long getAgencyWage() { return agencyWage; }
    long getPermanentWage() { return permanentWage; }
    long getHiringCost() { return hiringCost; }
    long getDailyPayroll() { return dailyPayroll; }
}
