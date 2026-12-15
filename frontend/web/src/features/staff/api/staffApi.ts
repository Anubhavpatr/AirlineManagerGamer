import { z } from "zod";
import { httpGet, httpPost } from "../../../shared/api/httpClient";
import { CHARACTERISTICS } from "../../operations/api/operationsApi";

/**
 * Mirrors staff-service's HTTP API (docs/next/round-10-brief.md, Part 2 A "HTTP API"; frozen for
 * round 10). Versioned with the backend: change both together. The player is taken from the JWT
 * only. Every response is parsed with the schema next to it; the types are inferred. Amounts are
 * whole CASH. What the table names is required; `wages`, `byAsset` and `pendingHiring` are
 * tolerant (decisions 1 and 2 of docs/decisions/agent-staffui.md), so the page still renders against
 * a backend that leaves them out. Round 12 (docs/next/round-12-brief.md, T-g): `levels`, `training`,
 * `managers` and the new wages are additive and `.optional()`; `POST /training` and
 * `GET /training/{requestId}` (decision 1 of docs/decisions/agent-trainingui.md).
 */

const count = z.number().int().min(0);
const amount = z.number().int().min(0);

/** Round 12 (brief T-a, T-b): the four training areas, in the brief's order. */
export const TRAINING_AREAS = ["GROUND", "CABIN", "COMMERCIAL", "TECHNICAL"] as const;
export const TrainingAreaSchema = z.enum(TRAINING_AREAS);
export type TrainingArea = z.infer<typeof TrainingAreaSchema>;

/** Round 12 (brief T-c): recruit → ENTRY → PROFESSIONAL → MANAGER. */
export const TRAINING_STEPS = ["ENTRY", "PROFESSIONAL", "MANAGER"] as const;
export const TrainingStepSchema = z.enum(TRAINING_STEPS);
export type TrainingStep = z.infer<typeof TrainingStepSchema>;

const CharacteristicSchema = z.enum(CHARACTERISTICS);

/** Wages per worker and game day, and the one-off cost of hiring one agency worker permanently. */
export const StaffWagesSchema = z.object({
  agencyPerDay: amount,
  permanentPerDay: amount,
  hiringCost: amount,
  /** Additive (round 12, T-g): wages per level and the training cost per worker and step. */
  entryPerDay: amount.optional(),
  professionalPerDay: amount.optional(),
  managerPerDay: amount.optional(),
  trainingCost: z.object({ ENTRY: amount, PROFESSIONAL: amount, MANAGER: amount }).optional()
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

/** Count per training area. */
const PerAreaSchema = z.object({ GROUND: count, CABIN: count, COMMERCIAL: count, TECHNICAL: count });
export type PerArea = z.infer<typeof PerAreaSchema>;

/** Round 12 (T-g): permanent workers by level; `recruits + Σ entry + Σ professional + managers = permanentWorkers`. */
export const StaffLevelsSchema = z.object({
  recruits: count,
  entry: PerAreaSchema,
  professional: PerAreaSchema,
  managers: count
});
export type StaffLevels = z.infer<typeof StaffLevelsSchema>;

/** One gauge of an area (T-d): `units` filled so far, `size` units per full gauge, `points` earned. */
export const GaugeSchema = z.object({
  characteristic: CharacteristicSchema,
  units: count,
  size: z.number().int().positive(),
  points: count
});
export type Gauge = z.infer<typeof GaugeSchema>;

/** One training area: its three characteristics (A, B, C), the trained counts and the three gauges. */
export const TrainingAreaBlockSchema = z.object({
  area: TrainingAreaSchema,
  characteristics: z.array(CharacteristicSchema),
  entry: count,
  professional: count,
  gauges: z.array(GaugeSchema)
});
export type TrainingAreaBlock = z.infer<typeof TrainingAreaBlockSchema>;

/** PAYMENT_PENDING → TRAINED, REJECTED or TIMED_OUT. */
export const TrainingStatusSchema = z.enum(["PAYMENT_PENDING", "TRAINED", "REJECTED", "TIMED_OUT"]);
export type TrainingStatus = z.infer<typeof TrainingStatusSchema>;

/** The 202 of `POST /training`, `GET /training/{requestId}` and `training.pending` of the read model. */
export const TrainingSchema = z.object({
  requestId: z.string(),
  area: TrainingAreaSchema,
  step: TrainingStepSchema,
  workers: count,
  cost: amount,
  status: TrainingStatusSchema,
  /** The workers actually trained (capped at those still eligible when paid); null unless TRAINED. */
  trained: count.nullable().optional()
});
export type Training = z.infer<typeof TrainingSchema>;

/** Points from training per characteristic (T-d), 0..150 each. */
export const TrainingPointsSchema = z.object({
  VALUE_FOR_MONEY: count,
  COMFORT: count,
  RELIABILITY: count,
  ONBOARD_EXPERIENCE: count,
  EXTRAS: count,
  SAFETY: count
});
export type TrainingPoints = z.infer<typeof TrainingPointsSchema>;

/** Round 12 (T-g): the four areas in T-b order, today's points and the training waiting for the wallet. */
export const TrainingOverviewSchema = z.object({
  areas: z.array(TrainingAreaBlockSchema),
  points: TrainingPointsSchema,
  pending: TrainingSchema.nullable().optional()
});
export type TrainingOverview = z.infer<typeof TrainingOverviewSchema>;

/** Round 12 (T-e): managers, the workers they cover and what that saves; the surcharge past the ratio. */
export const ManagersSchema = z.object({
  managers: count,
  coverPerManager: count,
  covered: count,
  savingPerDay: amount,
  overRatio: z.boolean(),
  surchargePerDay: amount
});
export type Managers = z.infer<typeof ManagersSchema>;

/** Round 13 (U-e): what the staff researches give; all 0 before the first. The wages and cover already include them. */
export const StaffPerksSchema = z.object({
  hiringDiscountPercent: count,
  trainingDiscountPercent: count,
  managerCoverBonus: count
});
export type StaffPerks = z.infer<typeof StaffPerksSchema>;

/** `GET /api/staff`, and the 200 of a retirement. All zeros and `pendingHiring: null` before the first asset. */
export const StaffSchema = z.object({
  jobs: count,
  agencyWorkers: count,
  permanentWorkers: count,
  idleWorkers: count,
  dailyPayroll: amount,
  wages: StaffWagesSchema.optional(),
  byAsset: StaffByAssetSchema.optional(),
  pendingHiring: PendingHiringSchema.nullable().optional(),
  /** Additive (round 12, T-g): missing against an older backend, and the page then shows no training. */
  levels: StaffLevelsSchema.optional(),
  training: TrainingOverviewSchema.optional(),
  managers: ManagersSchema.optional(),
  /** Additive (round 13, U-e). */
  perks: StaffPerksSchema.optional()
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
  hiringNotFound: "staff.hiring_not_found",
  /** Round 12 (T-g): training. */
  invalidArea: "staff.invalid_area",
  invalidTrainingStep: "staff.invalid_training_step",
  notEnoughTrainableWorkers: "staff.not_enough_trainable_workers",
  trainingPending: "staff.training_pending",
  trainingNotFound: "staff.training_not_found"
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

export interface TrainingRequest {
  area: TrainingArea;
  step: TrainingStep;
  workers: number;
}

/** Round 12: `202` PAYMENT_PENDING; the cost is paid through the wallet; poll `getTraining` until it settles. */
export function trainStaff(request: TrainingRequest): Promise<Training> {
  return httpPost("/staff/training", request, TrainingSchema);
}

export function getTraining(requestId: string): Promise<Training> {
  return httpGet(`/staff/training/${encodeURIComponent(requestId)}`, TrainingSchema);
}
