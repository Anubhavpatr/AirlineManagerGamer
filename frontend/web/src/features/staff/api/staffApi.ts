import { z } from "zod";
import { httpGet, httpPost } from "../../../shared/api/httpClient";

/**
 * Mirrors staff-service's HTTP API (docs/next/round-10-brief.md, Part 2 A "HTTP API"; frozen for
 * round 10). Versioned with the backend: change both together. The player is taken from the JWT
 * only. Every response is parsed with the schema next to it; the types are inferred. Amounts are
 * whole CASH. What the table names is required; `wages`, `byAsset` and `pendingHiring` are
 * tolerant (decisions 1 and 2 of docs/decisions/agent-staffui.md), so the page still renders against
 * a backend that leaves them out.
 */

const count = z.number().int().min(0);
const amount = z.number().int().min(0);

/** Wages per worker and game day, and the one-off cost of hiring one agency worker permanently. */
export const StaffWagesSchema = z.object({
  agencyPerDay: amount,
  permanentPerDay: amount,
  hiringCost: amount
});
export type StaffWages = z.infer<typeof StaffWagesSchema>;

/** Jobs per asset kind. */
export const StaffByAssetSchema = z.object({
  hubs: count,
  routes: count,
  aircraft: count
});
export type StaffByAsset = z.infer<typeof StaffByAssetSchema>;

/** The hiring still waiting for the wallet, as the read model carries it. */
export const PendingHiringSchema = z.object({
  requestId: z.string(),
  workers: count,
  cost: amount
});
export type PendingHiring = z.infer<typeof PendingHiringSchema>;

/** `GET /api/staff`, and the 200 of a retirement. All zeros and `pendingHiring: null` before the first asset. */
export const StaffSchema = z.object({
  jobs: count,
  agencyWorkers: count,
  permanentWorkers: count,
  idleWorkers: count,
  dailyPayroll: amount,
  wages: StaffWagesSchema.optional(),
  byAsset: StaffByAssetSchema.optional(),
  pendingHiring: PendingHiringSchema.nullable().optional()
});
export type Staff = z.infer<typeof StaffSchema>;

/** PAYMENT_PENDING → HIRED, REJECTED or TIMED_OUT. */
export const HiringStatusSchema = z.enum(["PAYMENT_PENDING", "HIRED", "REJECTED", "TIMED_OUT"]);
export type HiringStatus = z.infer<typeof HiringStatusSchema>;

/** The 202 of `POST /hiring` (status PAYMENT_PENDING) and `GET /hiring/{requestId}`. */
export const HiringSchema = z.object({
  requestId: z.string(),
  workers: count,
  cost: amount,
  status: HiringStatusSchema
});
export type Hiring = z.infer<typeof HiringSchema>;

/** Stable error codes of staff-service the client has words for. */
export const STAFF_ERRORS = {
  invalidWorkers: "staff.invalid_workers",
  notEnoughAgencyWorkers: "staff.not_enough_agency_workers",
  hiringPending: "staff.hiring_pending",
  notEnoughIdleWorkers: "staff.not_enough_idle_workers",
  hiringNotFound: "staff.hiring_not_found"
} as const;
export type StaffErrorCode = (typeof STAFF_ERRORS)[keyof typeof STAFF_ERRORS];

export function getStaff(): Promise<Staff> {
  return httpGet("/staff", StaffSchema);
}

/** `202`: the hiring is paid through the wallet; poll `getHiring` until it settles. */
export function hireStaff(workers: number): Promise<Hiring> {
  return httpPost("/staff/hiring", { workers }, HiringSchema);
}

export function getHiring(requestId: string): Promise<Hiring> {
  return httpGet(`/staff/hiring/${encodeURIComponent(requestId)}`, HiringSchema);
}

/** `200` with the workforce after the retirement (free and immediate). */
export function retireStaff(workers: number): Promise<Staff> {
  return httpPost("/staff/retirement", { workers }, StaffSchema);
}
