import { z } from "zod";
import { httpDelete, httpGet, httpPost, httpPut } from "../../../shared/api/httpClient";

/**
 * Mirrors fleet-service's HTTP API (docs/next/fleet-service-brief.md, "HTTP API"; frozen for
 * phase 6a). Versioned with the backend: change both together. The player is taken from the JWT only.
 * Every response is parsed with the schema next to it; the types are inferred from the schemas.
 */

/** One aircraft type in the catalogue (reference data, read-only). */
export const AircraftModelSchema = z.object({
  /** Short code, e.g. "AM-220". */
  modelId: z.string(),
  name: z.string(),
  maker: z.string(),
  rangeKm: z.number(),
  cruiseKmh: z.number(),
  /** Runway category the model needs at both ends of a route, 1..10. */
  category: z.number().int(),
  /** Cabin space in Economy-seat units: economy + 2·business + 3·first must fit in it. */
  cabinUnits: z.number().int(),
  maxBusiness: z.number().int(),
  maxFirst: z.number().int(),
  /** Purchase price in CASH units. */
  price: z.number(),
  checkACost: z.number(),
  checkDCost: z.number(),
  /** Only with `?routeId=`: whether the model can serve that route. Null otherwise. */
  fits: z.boolean().nullable(),
  /** Only with `?routeId=`: most round trips a week on that route. Null otherwise. */
  maxWeeklyRotations: z.number().int().nullable()
});
export type AircraftModel = z.infer<typeof AircraftModelSchema>;

export const AircraftStatusSchema = z.enum(["PENDING_PAYMENT", "IN_SERVICE", "CANCELLED"]);
export type AircraftStatus = z.infer<typeof AircraftStatusSchema>;

export const CheckTypeSchema = z.enum(["A", "D"]);
export type CheckType = z.infer<typeof CheckTypeSchema>;

/** Seats per class. */
export const CabinLayoutSchema = z.object({
  economy: z.number().int(),
  business: z.number().int(),
  first: z.number().int()
});
export type CabinLayout = z.infer<typeof CabinLayoutSchema>;

export const AssignmentSchema = z.object({
  routeId: z.string(),
  weeklyRotations: z.number().int()
});
export type Assignment = z.infer<typeof AssignmentSchema>;

/** One aircraft owned by the player. */
export const AircraftSchema = CabinLayoutSchema.extend({
  aircraftId: z.string(),
  modelId: z.string(),
  modelName: z.string(),
  registration: z.string(),
  status: AircraftStatusSchema,
  /** 0..100, derived from game time on every read. */
  wearPercent: z.number(),
  /** 1..5, one band per 30 game days since the last Check D. */
  ageBand: z.number().int(),
  assignment: AssignmentSchema.nullable(),
  /** A check whose payment is still pending. */
  pendingCheck: CheckTypeSchema.nullable(),
  price: z.number(),
  /** ISO-8601 instant. */
  orderedAt: z.string(),
  /** ISO-8601 instant, null until delivered. */
  deliveredAt: z.string().nullable(),
  /** Why the order was cancelled (e.g. a wallet rejection code); null otherwise. */
  cancelReason: z.string().nullable()
});
export type Aircraft = z.infer<typeof AircraftSchema>;

export interface BuyAircraftRequest extends CabinLayout {
  modelId: string;
}

/** The 202 answer: payment is requested, the aircraft is PENDING_PAYMENT until the wallet answers. */
export const BuyAircraftAcceptedSchema = z.object({
  aircraftId: z.string(),
  status: AircraftStatusSchema,
  price: z.number()
});
export type BuyAircraftAccepted = z.infer<typeof BuyAircraftAcceptedSchema>;

export interface AssignRequest {
  routeId: string;
  weeklyRotations: number;
}

/** The 202 answer to a check request: paid through the same saga as a purchase. */
export const CheckAcceptedSchema = z.object({
  aircraftId: z.string(),
  check: CheckTypeSchema,
  cost: z.number()
});
export type CheckAccepted = z.infer<typeof CheckAcceptedSchema>;

/** Stable error codes from fleet-service's ProblemDetail responses. */
export const FLEET_ERRORS = {
  modelNotFound: "fleet.model_not_found",
  aircraftNotFound: "fleet.aircraft_not_found",
  invalidCabin: "fleet.invalid_cabin",
  outOfRange: "fleet.out_of_range",
  runwayTooShort: "fleet.runway_too_short",
  weeklyHoursExceeded: "fleet.weekly_hours_exceeded",
  routeNotActive: "fleet.route_not_active",
  aircraftNotInService: "fleet.aircraft_not_in_service",
  aircraftWornOut: "fleet.aircraft_worn_out",
  paymentPending: "fleet.payment_pending",
  checkNotNeeded: "fleet.check_not_needed"
} as const;

export type FleetErrorCode = (typeof FLEET_ERRORS)[keyof typeof FLEET_ERRORS];

const aircraftPath = (id: string) => `/fleet/aircraft/${encodeURIComponent(id)}`;

/** Errors are thrown as ApiError (status, code, detail) by the http client. */
export function listModels(routeId?: string | null): Promise<AircraftModel[]> {
  const query = routeId ? `?routeId=${encodeURIComponent(routeId)}` : "";
  return httpGet(`/fleet/models${query}`, z.array(AircraftModelSchema));
}

export function buyAircraft(body: BuyAircraftRequest): Promise<BuyAircraftAccepted> {
  return httpPost("/fleet/aircraft", body, BuyAircraftAcceptedSchema);
}

export function listAircraft(): Promise<Aircraft[]> {
  return httpGet("/fleet/aircraft", z.array(AircraftSchema));
}

export function getAircraft(aircraftId: string): Promise<Aircraft> {
  return httpGet(aircraftPath(aircraftId), AircraftSchema);
}

/** Allowed only while the aircraft is unassigned. */
export function reconfigureCabin(aircraftId: string, cabin: CabinLayout): Promise<Aircraft> {
  return httpPut(`${aircraftPath(aircraftId)}/cabin`, cabin, AircraftSchema);
}

/** Assigns, or reassigns, the aircraft to one of the player's ACTIVE routes. */
export function assignAircraft(aircraftId: string, body: AssignRequest): Promise<Aircraft> {
  return httpPut(`${aircraftPath(aircraftId)}/assignment`, body, AircraftSchema);
}

export function unassignAircraft(aircraftId: string): Promise<void> {
  return httpDelete(`${aircraftPath(aircraftId)}/assignment`);
}

export function requestCheck(aircraftId: string, type: CheckType): Promise<CheckAccepted> {
  return httpPost(`${aircraftPath(aircraftId)}/checks`, { type }, CheckAcceptedSchema);
}
