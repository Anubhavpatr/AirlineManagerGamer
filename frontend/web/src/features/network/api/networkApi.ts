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
}

export interface OpenRouteRequest {
  from: string;
  to: string;
}

/** The 202 answer: payment is requested, the route is PENDING_PAYMENT until the wallet answers. */
export interface OpenRouteAccepted {
  routeId: string;
  status: RouteStatus;
  cost: number;
}

/** Stable error codes from network-service's ProblemDetail responses. */
export const NETWORK_ERRORS = {
  sameAirport: "network.same_airport",
  airportNotFound: "network.airport_not_found",
  routeExists: "network.route_exists",
  routeNotActive: "network.route_not_active",
  routeNotFound: "network.route_not_found"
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
