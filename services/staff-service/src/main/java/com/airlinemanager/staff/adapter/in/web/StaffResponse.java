package com.airlinemanager.staff.adapter.in.web;

import com.airlinemanager.staff.application.port.in.WorkforceView;

/**
 * {@code GET /api/staff} and the {@code POST /api/staff/retirement} answer (frozen, round 10 brief, A). Before the
 * first asset all zeros and {@code pendingHiring} {@code null}. {@code byAsset}: jobs per asset kind (decision D2).
 */
record StaffResponse(int jobs, int agencyWorkers, int permanentWorkers, int idleWorkers, long dailyPayroll,
                     WagesDto wages, ByAssetDto byAsset, PendingHiringDto pendingHiring) {

    record WagesDto(long agencyPerDay, long permanentPerDay, long hiringCost) {
    }

    record ByAssetDto(int hubs, int routes, int aircraft) {
    }

    record PendingHiringDto(String requestId, int workers, long cost) {
    }

    static StaffResponse from(WorkforceView v) {
        return new StaffResponse(v.jobs(), v.agencyWorkers(), v.permanentWorkers(), v.idleWorkers(), v.dailyPayroll(),
                new WagesDto(v.wages().agencyPerDay(), v.wages().permanentPerDay(), v.wages().hiringCost()),
                new ByAssetDto(v.hubJobs(), v.routeJobs(), v.aircraftJobs()),
                v.pendingHiring().map(h -> new PendingHiringDto(h.requestId().toString(), h.workers(), h.cost()))
                        .orElse(null));
    }
}
