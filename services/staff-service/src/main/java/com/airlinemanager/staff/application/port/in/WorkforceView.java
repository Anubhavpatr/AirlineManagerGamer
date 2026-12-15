package com.airlinemanager.staff.application.port.in;

import com.airlinemanager.staff.domain.model.HiringRequest;
import com.airlinemanager.staff.domain.model.ResearchPerks;
import com.airlinemanager.staff.domain.model.StaffLevels;
import com.airlinemanager.staff.domain.model.TrainingCosts;
import com.airlinemanager.staff.domain.model.TrainingRequest;
import com.airlinemanager.staff.domain.model.Wages;
import com.airlinemanager.staff.domain.model.Workforce;

import java.util.Optional;

/**
 * The staff read model of {@code GET /api/staff} (round 10 brief, A). {@code wages}: the configured wages (what a
 * hire costs now); {@code hubJobs}/{@code routeJobs}/{@code aircraftJobs}: jobs per asset kind (decision D2).
 * Round 12 (brief T-g): {@code levels}, the configured {@code trainingCosts} and the {@code pendingTraining}; the
 * gauges, points and managers block are derived from {@code levels} by the domain rules.
 * Round 13 (brief U-e): {@code wages} and {@code trainingCosts} are the player's effective values, with the research
 * {@code perks} applied.
 */
public record WorkforceView(int jobs, int agencyWorkers, int permanentWorkers, int idleWorkers, long dailyPayroll,
                            Wages wages, int hubJobs, int routeJobs, int aircraftJobs,
                            Optional<HiringRequest> pendingHiring, StaffLevels levels, TrainingCosts trainingCosts,
                            Optional<TrainingRequest> pendingTraining, ResearchPerks perks) {

    /** Round 12 shape: no research perks. */
    public WorkforceView(int jobs, int agencyWorkers, int permanentWorkers, int idleWorkers, long dailyPayroll,
                         Wages wages, int hubJobs, int routeJobs, int aircraftJobs,
                         Optional<HiringRequest> pendingHiring, StaffLevels levels, TrainingCosts trainingCosts,
                         Optional<TrainingRequest> pendingTraining) {
        this(jobs, agencyWorkers, permanentWorkers, idleWorkers, dailyPayroll, wages, hubJobs, routeJobs, aircraftJobs,
                pendingHiring, levels, trainingCosts, pendingTraining, ResearchPerks.NONE);
    }

    /** Round 10 shape: every permanent worker a recruit, default training costs, no training. */
    public WorkforceView(int jobs, int agencyWorkers, int permanentWorkers, int idleWorkers, long dailyPayroll,
                         Wages wages, int hubJobs, int routeJobs, int aircraftJobs,
                         Optional<HiringRequest> pendingHiring) {
        this(jobs, agencyWorkers, permanentWorkers, idleWorkers, dailyPayroll, wages, hubJobs, routeJobs, aircraftJobs,
                pendingHiring, StaffLevels.recruitsOnly(permanentWorkers), TrainingCosts.defaults(), Optional.empty());
    }

    /** Before the first asset, with the default training costs. */
    public static WorkforceView empty(Wages wages) {
        return empty(wages, TrainingCosts.defaults());
    }

    /** Before the first asset: all zeros, nothing pending. */
    public static WorkforceView empty(Wages wages, TrainingCosts costs) {
        return empty(wages, costs, ResearchPerks.NONE);
    }

    /** Before the first asset, with research perks ({@code wages} and {@code costs} already effective). */
    public static WorkforceView empty(Wages wages, TrainingCosts costs, ResearchPerks perks) {
        return new WorkforceView(0, 0, 0, 0, 0, wages, 0, 0, 0, Optional.empty(), StaffLevels.none(), costs,
                Optional.empty(), perks);
    }

    public static WorkforceView of(Workforce w, Wages wages, TrainingCosts costs) {
        return of(w, wages, costs, ResearchPerks.NONE);
    }

    /** {@code wages} and {@code costs} are the effective values, {@code perks} already applied. */
    public static WorkforceView of(Workforce w, Wages wages, TrainingCosts costs, ResearchPerks perks) {
        return new WorkforceView(w.jobs(), w.agency(), w.permanent(), w.idle(), w.dailyPayroll(), wages, w.hubJobs(),
                w.routeJobs(), w.aircraftJobs(), w.pendingHiring(), w.levels(), costs, w.pendingTraining(), perks);
    }
}
