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
  maxWeeklyRotations: z.number().int().nullable(),
  /**
   * Additive (round 8, ADR 0028): the model needs a research the player has not finished, so it
   * cannot be ordered (`fleet.model_locked`). Missing or null means not locked.
   */
  locked: z.boolean().nullable().optional(),
  /** Additive (round 8): the research that unlocks the model (`AIR-<modelId>`); null for models open from the start. */
  unlockResearchId: z.string().nullable().optional(),
  /** Additive (round 13, U-c): tonnes a freighter carries (its `cabinUnits` is 0); missing or 0 for a passenger model. */
  cargoTonnes: z.number().int().min(0).optional()
});
export type AircraftModel = z.infer<typeof AircraftModelSchema>;

/**
 * PENDING_PAYMENT → IN_DELIVERY (paid, on its way, round 6) → IN_SERVICE → SOLD (terminal, round 6);
 * PENDING_PAYMENT → CANCELLED. The list never contains SOLD aircraft.
 */
export const AircraftStatusSchema = z.enum(["PENDING_PAYMENT", "IN_DELIVERY", "IN_SERVICE", "CANCELLED", "SOLD"]);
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
  cancelReason: z.string().nullable(),
  /**
   * Additive (round 6): ISO-8601 instant the aircraft reaches the player while IN_DELIVERY, null
   * once delivered. Optional so a backend without the field still parses.
   */
  deliveryDueAt: z.string().nullable().optional(),
  /**
   * Additive (round 6, `GET /aircraft/{id}`): minutes of the week (0..10079, Monday 00:00) at which
   * a round trip starts. Present while assigned; the list may leave it out.
   */
  departures: z.array(z.number().int().min(0).max(10_079)).nullable().optional(),
  /** Additive (round 6): one round trip on the assigned route, in game minutes. Null when unassigned. */
  roundTripMinutes: z.number().int().positive().nullable().optional(),
  /** Additive (round 6): share of the week flown, a fraction 0..1 (rotations × round trip / 10,080). */
  utilisation: z.number().min(0).nullable().optional(),
  /** Additive (round 13, U-c): tonnes a freighter carries (no seats); missing or 0 for a passenger aircraft. */
  cargoTonnes: z.number().int().min(0).optional()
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

/** `GET …/sale-quote` (round 6): what the market pays now; the price guard of the sale compares with it. */
export const SaleQuoteSchema = z.object({
  /** Cash paid on sale, never below `partsValue`. */
  value: z.number(),
  /** The floor: 10 % of the purchase price. */
  partsValue: z.number(),
  ageBand: z.number().int(),
  /** Wear percent, 0..100. */
  wear: z.number()
});
export type SaleQuote = z.infer<typeof SaleQuoteSchema>;

/** The 202 answer to a sale: the aircraft is SOLD; the credit goes through the wallet. */
export const SaleAcceptedSchema = z.object({
  aircraftId: z.string(),
  value: z.number(),
  requestId: z.string()
});
export type SaleAccepted = z.infer<typeof SaleAcceptedSchema>;

/** Replaces the whole week: every departure is a minute of the week starting a round trip. */
export interface ScheduleRequest {
  routeId: string;
  departures: number[];
}

/**
 * `GET /fleet/orders/quote` (round 11, brief F-a and F-c): the discount for `quantity` aircraft of one
 * model, capped at `capBp`. Amounts in whole CASH, discounts in basis points.
 */
export const OrderQuoteSchema = z.object({
  modelId: z.string(),
  quantity: z.number().int().min(1),
  listPrice: z.number().int().min(0),
  discountBp: z.number().int().min(0),
  unitPrice: z.number().int().min(0),
  total: z.number().int().min(0),
  capBp: z.number().int().min(0)
});
export type OrderQuote = z.infer<typeof OrderQuoteSchema>;

/** PAYMENT_PENDING → PAID → COMPLETED, or REJECTED, or TIMED_OUT (brief F-b). */
export const AircraftOrderStatusSchema = z.enum(["PAYMENT_PENDING", "PAID", "COMPLETED", "REJECTED", "TIMED_OUT"]);
export type AircraftOrderStatus = z.infer<typeof AircraftOrderStatusSchema>;

/** The 202 of `POST /fleet/orders` (PAYMENT_PENDING, nothing created) and `GET /fleet/orders/{orderId}`. */
export const AircraftOrderSchema = z.object({
  orderId: z.string(),
  modelId: z.string(),
  quantity: z.number().int().min(1),
  unitPrice: z.number().int().min(0),
  discountBp: z.number().int().min(0),
  total: z.number().int().min(0),
  status: AircraftOrderStatusSchema,
  /** Aircraft created so far, 0..quantity. */
  created: z.number().int().min(0),
  aircraftIds: z.array(z.string())
});
export type AircraftOrder = z.infer<typeof AircraftOrderSchema>;

export interface PlaceOrderRequest extends CabinLayout {
  modelId: string;
  quantity: number;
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
  checkNotNeeded: "fleet.check_not_needed",
  // Round 6
  aircraftAssigned: "fleet.aircraft_assigned",
  saleValueChanged: "fleet.sale_value_changed",
  scheduleOverlap: "fleet.schedule_overlap",
  invalidSchedule: "fleet.invalid_schedule",
  // Round 8
  modelLocked: "fleet.model_locked",
  // Round 11 (multiple-aircraft orders, brief F-c)
  invalidQuantity: "fleet.invalid_quantity",
  orderNotFound: "fleet.order_not_found"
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

/** What selling the aircraft now would pay. */
export function getSaleQuote(aircraftId: string): Promise<SaleQuote> {
  return httpGet(`${aircraftPath(aircraftId)}/sale-quote`, SaleQuoteSchema);
}

/** Sells for at least `minValue` (the quote shown), else 409 `fleet.sale_value_changed`. */
export function sellAircraft(aircraftId: string, minValue: number): Promise<SaleAccepted> {
  return httpPost(`${aircraftPath(aircraftId)}/sale`, { minValue }, SaleAcceptedSchema);
}

/** Replaces the aircraft's weekly departures on the route (round 6). Answers the updated aircraft. */
export function setSchedule(aircraftId: string, body: ScheduleRequest): Promise<Aircraft> {
  return httpPut(`${aircraftPath(aircraftId)}/schedule`, body, AircraftSchema);
}

/** What `quantity` aircraft of the model would cost now, with the multiple-purchase discount (round 11). */
export function getOrderQuote(modelId: string, quantity: number): Promise<OrderQuote> {
  return httpGet(`/fleet/orders/quote?modelId=${encodeURIComponent(modelId)}&quantity=${quantity}`, OrderQuoteSchema);
}

/** `202`: the total is requested from the wallet; poll `getOrder` until it settles (round 11). */
export function placeOrder(body: PlaceOrderRequest): Promise<AircraftOrder> {
  return httpPost("/fleet/orders", body, AircraftOrderSchema);
}

export function getOrder(orderId: string): Promise<AircraftOrder> {
  return httpGet(`/fleet/orders/${encodeURIComponent(orderId)}`, AircraftOrderSchema);
}
