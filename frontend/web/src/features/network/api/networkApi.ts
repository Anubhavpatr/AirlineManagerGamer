import { request } from "../../../shared/api/httpClient";

/**
 * Mirrors network-service's HTTP API (docs/next/network-service-brief.md, "HTTP API").
 * Versioned with the backend: change both together. The player is taken from the JWT only.
 */
export type RouteStatus = "PENDING_PAYMENT" | "ACTIVE" | "CANCELLED" | "CLOSED";

/** Why a route request was cancelled; null for routes that were not cancelled. */
export type CancelReason = "wallet.insufficient_funds" | "network.payment_timeout";

export interface RouteView {
  routeId: string;
  /** IATA code of the origin airport. */
  from: string;
  /** IATA code of the destination airport. */
  to: string;
  status: RouteStatus;
  /** Opening cost in CASH units, decided by the server. */
  cost: number;
  distanceKm: number | null;
  cancelReason: CancelReason | null;
  /** ISO-8601 instant. */
  requestedAt: string;
  /** ISO-8601 instant, null until the route is ACTIVE. */
  openedAt: string | null;
  /** Round 4 (additive): the hub the route starts at; null for routes opened before hubs existed. */
  hubId?: string | null;
  /** Round 4 (additive): the price before the hub's discount. */
  grossCost?: number;
  /** Round 4 (additive): the discount applied to `grossCost`, 0..100. */
  discountPercent?: number;
}

export interface OpenRouteRequest {
  from: string;
  to: string;
}

/** The 202 answer: payment is requested, the route is PENDING_PAYMENT until the wallet answers. */
export interface OpenRouteAccepted {
  routeId: string;
  status: RouteStatus;
  /** Net price charged. */
  cost: number;
  /** Round 4 (additive). */
  grossCost?: number;
  /** Round 4 (additive). */
  discountPercent?: number;
}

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
  return request<OpenRouteAccepted>("POST", "/network/routes", body);
}

export function listRoutes(): Promise<RouteView[]> {
  return request<RouteView[]>("GET", "/network/routes");
}

export function getRoute(routeId: string): Promise<RouteView> {
  return request<RouteView>("GET", `/network/routes/${encodeURIComponent(routeId)}`);
}

/** Closes an ACTIVE route (204). Anything else is `409 network.route_not_active`. */
export function closeRoute(routeId: string): Promise<void> {
  return request<void>("DELETE", `/network/routes/${encodeURIComponent(routeId)}`);
}

/* ---------- Route quote (round 4) ---------- */

/** What opening `from → to` costs now. The browser shows these numbers; it never computes a price. */
export interface RouteQuote {
  from: string;
  to: string;
  distanceKm: number;
  grossPrice: number;
  /** 0..100. */
  discountPercent: number;
  /** Net price: what `POST /routes` will charge (barring a race at the same hub). */
  price: number;
  /** Routes ever opened at the origin hub. */
  routesOpenedAtHub: number;
  /** The discount the hub's next route gets after this one. */
  nextDiscountPercent: number;
}

/** `from` must be an ACTIVE hub (`409 network.hub_required`); under 100 km is `400 network.too_close`. */
export function quoteRoute(from: string, to: string): Promise<RouteQuote> {
  return request<RouteQuote>("GET", `/network/routes/quote?from=${encodeURIComponent(from)}&to=${encodeURIComponent(to)}`);
}

/* ---------- Hubs (round 4) ---------- */

export type HubStatus = "PENDING_PAYMENT" | "ACTIVE" | "CANCELLED";

export interface Hub {
  hubId: string;
  iata: string;
  name: string;
  city: string;
  countryCode: string;
  status: HubStatus;
  /** Whole CASH units; 0 for the free first hub. */
  price: number;
  free: boolean;
  /** Accepted aircraft categories are 1..runwayCategory. */
  runwayCategory: number;
  annualPassengers: number;
  taxPerFlight: number;
  /** ACTIVE routes from this hub. */
  routeCount: number;
  /** Total km of the hub's ACTIVE routes. */
  totalRouteKm: number;
  cancelReason: CancelReason | null;
  requestedAt: string;
  activeAt: string | null;
}

export interface HubQuote {
  iata: string;
  price: number;
  free: boolean;
  hubsOwned: number;
}

/** The 202 answer; `status` is ACTIVE at once when the hub is free. */
export interface HubAccepted {
  hubId: string;
  status: HubStatus;
  price: number;
}

export function listHubs(): Promise<Hub[]> {
  return request<Hub[]>("GET", "/network/hubs");
}

export function quoteHub(iata: string): Promise<HubQuote> {
  return request<HubQuote>("GET", `/network/hubs/quote?iata=${encodeURIComponent(iata)}`);
}

/** `409 network.hub_exists` if the player already has a hub there. */
export function buyHub(iata: string): Promise<HubAccepted> {
  return request<HubAccepted>("POST", "/network/hubs", { iata });
}

/* ---------- Audits (round 4) ---------- */

export type AuditStatus = "PENDING_PAYMENT" | "COMPLETED" | "CANCELLED";

/** A snapshot taken when the audit was paid. Demand is passengers per game week, each way. */
export interface AuditResult {
  distanceKm: number;
  routeCategory: number;
  trafficStars: number;
  taxPerFlight: number;
  demandEconomy: number;
  demandBusiness: number;
  demandFirst: number;
  grossPrice: number;
  discountPercent: number;
  price: number;
}

export interface Audit {
  auditId: string;
  from: string;
  to: string;
  status: AuditStatus;
  cost: number;
  cancelReason: CancelReason | null;
  requestedAt: string;
  completedAt: string | null;
  /** Null until COMPLETED. */
  result: AuditResult | null;
}

export interface AuditAccepted {
  auditId: string;
  status: AuditStatus;
  cost: number;
}

/** `from` must be an ACTIVE hub of the player (`409 network.hub_required`). */
export function requestAudit(body: { from: string; to: string }): Promise<AuditAccepted> {
  return request<AuditAccepted>("POST", "/network/audits", body);
}

/** The player's audits of this pair, newest first. */
export function listAudits(from: string, to: string): Promise<Audit[]> {
  return request<Audit[]>("GET", `/network/audits?from=${encodeURIComponent(from)}&to=${encodeURIComponent(to)}`);
}

/** Own audits only; anything else is `404 network.audit_not_found`. */
export function getAudit(auditId: string): Promise<Audit> {
  return request<Audit>("GET", `/network/audits/${encodeURIComponent(auditId)}`);
}
