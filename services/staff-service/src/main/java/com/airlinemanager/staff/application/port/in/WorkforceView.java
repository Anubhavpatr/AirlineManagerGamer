package com.airlinemanager.staff.application.port.in;

import com.airlinemanager.staff.domain.model.HiringRequest;
import com.airlinemanager.staff.domain.model.Wages;
import com.airlinemanager.staff.domain.model.Workforce;

import java.util.Optional;

/**
 * The staff read model of {@code GET /api/staff} (round 10 brief, A). {@code wages}: the configured wages (what a
 * hire costs now); {@code hubJobs}/{@code routeJobs}/{@code aircraftJobs}: jobs per asset kind (decision D2).
 */
public record WorkforceView(int jobs, int agencyWorkers, int permanentWorkers, int idleWorkers, long dailyPayroll,
                            Wages wages, int hubJobs, int routeJobs, int aircraftJobs,
                            Optional<HiringRequest> pendingHiring) {

    /** Before the first asset: all zeros, no pending hiring. */
    public static WorkforceView empty(Wages wages) {
        return new WorkforceView(0, 0, 0, 0, 0, wages, 0, 0, 0, Optional.empty());
    }

    public static WorkforceView of(Workforce w, Wages wages) {
        return new WorkforceView(w.jobs(), w.agency(), w.permanent(), w.idle(), w.dailyPayroll(), wages, w.hubJobs(),
                w.routeJobs(), w.aircraftJobs(), w.pendingHiring());
    }
}
