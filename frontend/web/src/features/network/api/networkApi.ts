import { z } from "zod";
import { httpDelete, httpGet, httpPost } from "../../../shared/api/httpClient";

/**
 * Mirrors network-service's HTTP API (docs/next/network-service-brief.md, "HTTP API").
 * Versioned with the backend: change both together. The player is taken from the JWT only.
 * Every response is parsed with the schema next to it; the types are inferred from the schemas.
 */
export const RouteStatusSchema = z.enum(["PENDING_PAYMENT", "ACTIVE", "CANCELLED", "CLOSED"]);
export type RouteStatus = z.infer<typeof RouteStatusSchema>;

/**
 * The cancel reasons the client has words for. The contract types the field as a string (a new
 * reason must not break the page): unknown reasons get a generic sentence (`cancelReasonText`).
 */
export type CancelReason = "wallet.insufficient_funds" | "network.payment_timeout";
const CancelReasonSchema = z.string().nullable();

export const RouteViewSchema = z.object({
  routeId: z.string(),
  /** IATA code of the origin airport. */
  from: z.string(),
  /** IATA code of the destination airport. */
  to: z.string(),
  status: RouteStatusSchema,
  /** Opening cost in CASH units, decided by the server. */
  cost: z.number(),
  distanceKm: z.number().nullable(),
  /** Why a route request was cancelled; null for routes that were not cancelled. */
  cancelReason: CancelReasonSchema,
  /** ISO-8601 instant. */
  requestedAt: z.string(),
  /** ISO-8601 instant, null until the route is ACTIVE. */
  openedAt: z.string().nullable(),
  /** Round 4 (additive): the hub the route starts at; null for routes opened before hubs existed. */
  hubId: z.string().nullable().optional(),
  /** Round 4 (additive): the price before the hub's discount. */
  grossCost: z.number().optional(),
  /** Round 4 (additive): the discount applied to `grossCost`, 0..100. */
  discountPercent: z.number().optional()
});
export type RouteView = z.infer<typeof RouteViewSchema>;

export interface OpenRouteRequest {
  from: string;
  to: string;
}

/** The 202 answer: payment is requested, the route is PENDING_PAYMENT until the wallet answers. */
export const OpenRouteAcceptedSchema = z.object({
  routeId: z.string(),
  status: RouteStatusSchema,
  /** Net price charged. */
  cost: z.number(),
  /** Round 4 (additive). */
  grossCost: z.number().optional(),
  /** Round 4 (additive). */
  discountPercent: z.number().optional()
});
export type OpenRouteAccepted = z.infer<typeof OpenRouteAcceptedSchema>;

/** Stable error codes from network-service's ProblemDetail responses. */
export const NETWORK_ERRORS = {
  sameAirport: "network.same_airport",
  airportNotFound: "network.airport_not_found",
  routeExists: "network.route_exists",
  routeNotActive: "network.route_not_active",
  routeNotFound: "network.route_not_found",
  /** 409: the origin is not an ACTIVE hub of the player. */
  hubRequired: "network.hub_required",
  /** 400: the two airports are less than 100 km apart. */
  tooClose: "network.too_close",
  /** 409: the player already has a hub at this airport. */
  hubExists: "network.hub_exists",
  hubNotFound: "network.hub_not_found",
  auditNotFound: "network.audit_not_found"
} as const;

/** Errors are thrown as ApiError (status, code, detail) by the http client. */
export function openRoute(body: OpenRouteRequest): Promise<OpenRouteAccepted> {
  return httpPost("/network/routes", body, OpenRouteAcceptedSchema);
}

export function listRoutes(): Promise<RouteView[]> {
  return httpGet("/network/routes", z.array(RouteViewSchema));
}

export function getRoute(routeId: string): Promise<RouteView> {
  return httpGet(`/network/routes/${encodeURIComponent(routeId)}`, RouteViewSchema);
}

/** Closes an ACTIVE route (204). Anything else is `409 network.route_not_active`. */
export function closeRoute(routeId: string): Promise<void> {
  return httpDelete(`/network/routes/${encodeURIComponent(routeId)}`);
}

/* ---------- Route quote (round 4) ---------- */

/** What opening `from → to` costs now. The browser shows these numbers; it never computes a price. */
export const RouteQuoteSchema = z.object({
  from: z.string(),
  to: z.string(),
  distanceKm: z.number(),
  grossPrice: z.number(),
  /** 0..100. */
  discountPercent: z.number(),
  /** Net price: what `POST /routes` will charge (barring a race at the same hub). */
  price: z.number(),
  /** Routes ever opened at the origin hub. */
  routesOpenedAtHub: z.number().int(),
  /** The discount the hub's next route gets after this one. */
  nextDiscountPercent: z.number()
});
export type RouteQuote = z.infer<typeof RouteQuoteSchema>;

/** `from` must be an ACTIVE hub (`409 network.hub_required`); under 100 km is `400 network.too_close`. */
export function quoteRoute(from: string, to: string): Promise<RouteQuote> {
  return httpGet(`/network/routes/quote?from=${encodeURIComponent(from)}&to=${encodeURIComponent(to)}`, RouteQuoteSchema);
}

/* ---------- Hubs (round 4) ---------- */

export const HubStatusSchema = z.enum(["PENDING_PAYMENT", "ACTIVE", "CANCELLED"]);
export type HubStatus = z.infer<typeof HubStatusSchema>;

export const HubSchema = z.object({
  hubId: z.string(),
  iata: z.string(),
  name: z.string(),
  city: z.string(),
  countryCode: z.string(),
  status: HubStatusSchema,
  /** Whole CASH units; 0 for the free first hub. */
  price: z.number(),
  free: z.boolean(),
  /** Accepted aircraft categories are 1..runwayCategory. */
  runwayCategory: z.number().int(),
  annualPassengers: z.number(),
  taxPerFlight: z.number(),
  /** ACTIVE routes from this hub. */
  routeCount: z.number().int(),
  /** Total km of the hub's ACTIVE routes. */
  totalRouteKm: z.number(),
  cancelReason: CancelReasonSchema,
  requestedAt: z.string(),
  activeAt: z.string().nullable()
});
export type Hub = z.infer<typeof HubSchema>;

export const HubQuoteSchema = z.object({
  iata: z.string(),
  price: z.number(),
  free: z.boolean(),
  hubsOwned: z.number().int()
});
export type HubQuote = z.infer<typeof HubQuoteSchema>;

/** The 202 answer; `status` is ACTIVE at once when the hub is free. */
export const HubAcceptedSchema = z.object({
  hubId: z.string(),
  status: HubStatusSchema,
  price: z.number()
});
export type HubAccepted = z.infer<typeof HubAcceptedSchema>;

export function listHubs(): Promise<Hub[]> {
  return httpGet("/network/hubs", z.array(HubSchema));
}

export function quoteHub(iata: string): Promise<HubQuote> {
  return httpGet(`/network/hubs/quote?iata=${encodeURIComponent(iata)}`, HubQuoteSchema);
}

/** `409 network.hub_exists` if the player already has a hub there. */
export function buyHub(iata: string): Promise<HubAccepted> {
  return httpPost("/network/hubs", { iata }, HubAcceptedSchema);
}

/* ---------- Audits (round 4) ---------- */

export const AuditStatusSchema = z.enum(["PENDING_PAYMENT", "COMPLETED", "CANCELLED"]);
export type AuditStatus = z.infer<typeof AuditStatusSchema>;

/** A snapshot taken when the audit was paid. Demand is passengers per game week, each way. */
export const AuditResultSchema = z.object({
  distanceKm: z.number(),
  routeCategory: z.number().int(),
  trafficStars: z.number().int(),
  taxPerFlight: z.number(),
  demandEconomy: z.number(),
  demandBusiness: z.number(),
  demandFirst: z.number(),
  grossPrice: z.number(),
  discountPercent: z.number(),
  price: z.number()
});
export type AuditResult = z.infer<typeof AuditResultSchema>;

export const AuditSchema = z.object({
  auditId: z.string(),
  from: z.string(),
  to: z.string(),
  status: AuditStatusSchema,
  cost: z.number(),
  cancelReason: CancelReasonSchema,
  requestedAt: z.string(),
  completedAt: z.string().nullable(),
  /** Null until COMPLETED. */
  result: AuditResultSchema.nullable()
});
export type Audit = z.infer<typeof AuditSchema>;

export const AuditAcceptedSchema = z.object({
  auditId: z.string(),
  status: AuditStatusSchema,
  cost: z.number()
});
export type AuditAccepted = z.infer<typeof AuditAcceptedSchema>;

/** `from` must be an ACTIVE hub of the player (`409 network.hub_required`). */
export function requestAudit(body: { from: string; to: string }): Promise<AuditAccepted> {
  return httpPost("/network/audits", body, AuditAcceptedSchema);
}

/** The player's audits of this pair, newest first. */
export function listAudits(from: string, to: string): Promise<Audit[]> {
  return httpGet(`/network/audits?from=${encodeURIComponent(from)}&to=${encodeURIComponent(to)}`, z.array(AuditSchema));
}

/** Own audits only; anything else is `404 network.audit_not_found`. */
export function getAudit(auditId: string): Promise<Audit> {
  return httpGet(`/network/audits/${encodeURIComponent(auditId)}`, AuditSchema);
}
