package com.airlinemanager.staff.application.port.in;

import com.airlinemanager.staff.domain.model.HiringRequest;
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
 */
public record WorkforceView(int jobs, int agencyWorkers, int permanentWorkers, int idleWorkers, long dailyPayroll,
                            Wages wages, int hubJobs, int routeJobs, int aircraftJobs,
                            Optional<HiringRequest> pendingHiring, StaffLevels levels, TrainingCosts trainingCosts,
                            Optional<TrainingRequest> pendingTraining) {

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
        return new WorkforceView(0, 0, 0, 0, 0, wages, 0, 0, 0, Optional.empty(), StaffLevels.none(), costs,
                Optional.empty());
    }

    public static WorkforceView of(Workforce w, Wages wages, TrainingCosts costs) {
        return new WorkforceView(w.jobs(), w.agency(), w.permanent(), w.idle(), w.dailyPayroll(), wages, w.hubJobs(),
                w.routeJobs(), w.aircraftJobs(), w.pendingHiring(), w.levels(), costs, w.pendingTraining());
    }
}
