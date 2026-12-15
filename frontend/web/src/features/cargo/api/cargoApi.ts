import { z } from "zod";
import { httpGet, httpPut } from "../../../shared/api/httpClient";

/**
 * Mirrors cargo-service's HTTP API (docs/next/round-13-brief.md, Part 1 C-e; frozen for round 13).
 * Versioned with the backend: change both together. The player is taken from the JWT only. Every
 * response is parsed with the schema next to it; the types are inferred. Amounts are whole CASH, cargo
 * whole tonnes. `serviceId` and `group` are plain strings (decision 2 of
 * docs/decisions/agent-cargoui.md): the page labels those it knows and shows the raw id of any other.
 */
const count = z.number().int().min(0);
const signed = z.number().int();

/** The two cargo characteristics (C-c), 0..1,000 with 500 neutral. */
export const CARGO_CHARACTERISTICS = ["TRANSIT", "COVERAGE"] as const;
export const CargoCharacteristicSchema = z.enum(CARGO_CHARACTERISTICS);
export type CargoCharacteristic = z.infer<typeof CargoCharacteristicSchema>;

/** One route's cargo market, and the 200 of a rate change. */
export const CargoRouteSchema = z.object({
  routeId: z.string(),
  from: z.string(),
  to: z.string(),
  distanceKm: count,
  /** Tonnes per direction and game day at the reference rate, before the characteristics. */
  demandPerDay: count,
  /** CASH per tonne. */
  referenceRate: z.number().int().positive(),
  rate: count,
  /** The rate from the next game day; null when no change is pending. */
  nextRate: count.nullable(),
  /** ISO game instant from which the rate may change again; null when it may change now. */
  rateChangeableAt: z.string().nullable(),
  /** Tonnes per direction the player's freighters fly on the route today. */
  capacityPerDay: count,
  freighters: count
});
export type CargoRoute = z.infer<typeof CargoRouteSchema>;

/** `GET /api/cargo`. `gameDay` is null before the world clock starts. */
export const CargoOverviewSchema = z.object({
  /** False until the research `GEN-CARGO-1` is done: every change is then `cargo.not_unlocked`. */
  unlocked: z.boolean(),
  gameDay: z.string().nullable(),
  characteristics: z.object({ TRANSIT: count.max(1000), COVERAGE: count.max(1000) }),
  /** Basis points of passenger demand lost to specialised cargo services, 0..400. */
  passengerDemandPenaltyBp: count,
  routes: z.array(CargoRouteSchema)
});
export type CargoOverview = z.infer<typeof CargoOverviewSchema>;

/** −2 and +2 are locked until researched, 0 is neutral. */
const SettingSchema = z.number().int().min(-2).max(2);

export const CargoServiceSchema = z.object({
  serviceId: z.string(),
  group: z.string(),
  characteristic: CargoCharacteristicSchema,
  pointsPerStep: count,
  /** Today's setting. */
  setting: SettingSchema,
  /** The setting from `effectiveFrom`; null when no change is pending. */
  nextSetting: SettingSchema.nullable(),
  effectiveFrom: z.string().nullable(),
  /** ISO game instant from which the service may change again; null when it may change now. */
  changeableAt: z.string().nullable(),
  budgetUnlocked: z.boolean(),
  premiumUnlocked: z.boolean(),
  /** Basis points of passenger demand lost per positive step (the specialised services). */
  passengerDemandPerStepBp: count
});
export type CargoService = z.infer<typeof CargoServiceSchema>;

/** `GET /api/cargo/services` and the 200 of a service change. */
export const CargoServicesSchema = z.object({
  /** All six, in catalogue order. */
  services: z.array(CargoServiceSchema),
  points: z.object({ TRANSIT: signed, COVERAGE: signed }),
  passengerDemandPenaltyBp: count
});
export type CargoServices = z.infer<typeof CargoServicesSchema>;

export const CargoDayStatusSchema = z.enum(["PENDING", "SETTLED", "UNPAID"]);
export type CargoDayStatus = z.infer<typeof CargoDayStatusSchema>;

/** One settled game day of cargo. */
export const CargoDaySchema = z.object({
  gameDay: z.string(),
  status: CargoDayStatusSchema,
  tonnes: count,
  revenue: count,
  flightCosts: count,
  serviceCost: count,
  /** revenue − flightCosts − serviceCost; negative on a losing day. */
  net: signed
});
export type CargoDay = z.infer<typeof CargoDaySchema>;

/** Stable error codes of cargo-service the client has words for. */
export const CARGO_ERRORS = {
  notUnlocked: "cargo.not_unlocked",
  routeNotFound: "cargo.route_not_found",
  rateOutOfRange: "cargo.rate_out_of_range",
  rateChangeCooldown: "cargo.rate_change_cooldown",
  unknownService: "cargo.unknown_service",
  invalidSetting: "cargo.invalid_setting",
  settingLocked: "cargo.setting_locked",
  serviceChangeCooldown: "cargo.service_change_cooldown",
  invalidDays: "cargo.invalid_days"
} as const;
export type CargoErrorCode = (typeof CARGO_ERRORS)[keyof typeof CARGO_ERRORS];

export function getCargo(): Promise<CargoOverview> {
  return httpGet("/cargo", CargoOverviewSchema);
}

/** `200` with the route's row; the rate applies from the next game day. */
export function setCargoRate(routeId: string, rate: number): Promise<CargoRoute> {
  return httpPut(`/cargo/routes/${encodeURIComponent(routeId)}/rate`, { rate }, CargoRouteSchema);
}

export function getCargoServices(): Promise<CargoServices> {
  return httpGet("/cargo/services", CargoServicesSchema);
}

/** `200` with the services; the setting applies from the next game day. */
export function changeCargoService(serviceId: string, setting: number): Promise<CargoServices> {
  return httpPut(`/cargo/services/${encodeURIComponent(serviceId)}`, { setting }, CargoServicesSchema);
}

/** The last `days` (1..14) cargo days, newest first. */
export function listCargoResults(days: number): Promise<CargoDay[]> {
  return httpGet(`/cargo/results?days=${days}`, z.array(CargoDaySchema));
}
