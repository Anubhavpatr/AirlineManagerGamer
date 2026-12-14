import { Hiring, Staff } from "../api/staffApi";

/** Test data for the staff tests only: one hub (25 jobs), a route (7) and an aircraft (8), all agency. */
export function staff(overrides: Partial<Staff> = {}): Staff {
  return {
    jobs: 40,
    agencyWorkers: 40,
    permanentWorkers: 0,
    idleWorkers: 0,
    dailyPayroll: 4_800,
    wages: { agencyPerDay: 120, permanentPerDay: 60, hiringCost: 300 },
    byAsset: { hubs: 25, routes: 7, aircraft: 8 },
    pendingHiring: null,
    ...overrides
  };
}

/** Before the first asset (brief: all zeros, `pendingHiring` null). */
export const emptyStaff = (): Staff => staff({ jobs: 0, agencyWorkers: 0, permanentWorkers: 0, idleWorkers: 0, dailyPayroll: 0, byAsset: { hubs: 0, routes: 0, aircraft: 0 } });

export function hiring(overrides: Partial<Hiring> = {}): Hiring {
  return { requestId: "h-1", workers: 10, cost: 3_000, status: "PAYMENT_PENDING", ...overrides };
}
