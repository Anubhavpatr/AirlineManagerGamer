import { request } from "../../../shared/api/httpClient";

/**
 * Mirrors fleet-service's HTTP API (docs/next/fleet-service-brief.md, "HTTP API"; frozen for
 * phase 6a). Versioned with the backend: change both together. The player is taken from the JWT only.
 */

/** One aircraft type in the catalogue (reference data, read-only). */
export interface AircraftModel {
  /** Short code, e.g. "AM-220". */
  modelId: string;
  name: string;
  maker: string;
  rangeKm: number;
  cruiseKmh: number;
  /** Runway category the model needs at both ends of a route, 1..10. */
  category: number;
  /** Cabin space in Economy-seat units: economy + 2·business + 3·first must fit in it. */
  cabinUnits: number;
  maxBusiness: number;
  maxFirst: number;
  /** Purchase price in CASH units. */
  price: number;
  checkACost: number;
  checkDCost: number;
  /** Only with `?routeId=`: whether the model can serve that route. Null otherwise. */
  fits: boolean | null;
  /** Only with `?routeId=`: most round trips a week on that route. Null otherwise. */
  maxWeeklyRotations: number | null;
}

export type AircraftStatus = "PENDING_PAYMENT" | "IN_SERVICE" | "CANCELLED";

export type CheckType = "A" | "D";

/** Seats per class. */
export interface CabinLayout {
  economy: number;
  business: number;
  first: number;
}

export interface Assignment {
  routeId: string;
  weeklyRotations: number;
}

/** One aircraft owned by the player. */
export interface Aircraft extends CabinLayout {
  aircraftId: string;
  modelId: string;
  modelName: string;
  registration: string;
  status: AircraftStatus;
  /** 0..100, derived from game time on every read. */
  wearPercent: number;
  /** 1..5, one band per 30 game days since the last Check D. */
  ageBand: number;
  assignment: Assignment | null;
  /** A check whose payment is still pending. */
  pendingCheck: CheckType | null;
  price: number;
  /** ISO-8601 instant. */
  orderedAt: string;
  /** ISO-8601 instant, null until delivered. */
  deliveredAt: string | null;
  /** Why the order was cancelled (e.g. a wallet rejection code); null otherwise. */
  cancelReason: string | null;
}

export interface BuyAircraftRequest extends CabinLayout {
  modelId: string;
}

/** The 202 answer: payment is requested, the aircraft is PENDING_PAYMENT until the wallet answers. */
export interface BuyAircraftAccepted {
  aircraftId: string;
  status: AircraftStatus;
  price: number;
}

export interface AssignRequest {
  routeId: string;
  weeklyRotations: number;
}

/** The 202 answer to a check request: paid through the same saga as a purchase. */
export interface CheckAccepted {
  aircraftId: string;
  check: CheckType;
  cost: number;
}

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
  return request<AircraftModel[]>("GET", `/fleet/models${query}`);
}

export function buyAircraft(body: BuyAircraftRequest): Promise<BuyAircraftAccepted> {
  return request<BuyAircraftAccepted>("POST", "/fleet/aircraft", body);
}

export function listAircraft(): Promise<Aircraft[]> {
  return request<Aircraft[]>("GET", "/fleet/aircraft");
}

export function getAircraft(aircraftId: string): Promise<Aircraft> {
  return request<Aircraft>("GET", aircraftPath(aircraftId));
}

/** Allowed only while the aircraft is unassigned. */
export function reconfigureCabin(aircraftId: string, cabin: CabinLayout): Promise<Aircraft> {
  return request<Aircraft>("PUT", `${aircraftPath(aircraftId)}/cabin`, cabin);
}

/** Assigns, or reassigns, the aircraft to one of the player's ACTIVE routes. */
export function assignAircraft(aircraftId: string, body: AssignRequest): Promise<Aircraft> {
  return request<Aircraft>("PUT", `${aircraftPath(aircraftId)}/assignment`, body);
}

export function unassignAircraft(aircraftId: string): Promise<void> {
  return request<void>("DELETE", `${aircraftPath(aircraftId)}/assignment`);
}

export function requestCheck(aircraftId: string, type: CheckType): Promise<CheckAccepted> {
  return request<CheckAccepted>("POST", `${aircraftPath(aircraftId)}/checks`, { type });
}
