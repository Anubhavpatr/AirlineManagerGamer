import { ApiError } from "../../../shared/api/ApiError";
import { HubQuote, NETWORK_ERRORS, RouteQuote } from "../api/networkApi";
import { MarketAirport } from "../api/worldApi";

/**
 * Display rules for the airport browser. Nothing here prices anything: prices and distances come
 * from the server's quotes; this only decides what to show, in what order, and what is disabled.
 */

/** Below this the server refuses a route (`network.too_close`); used to explain a quote, never to compute one. */
export const MIN_ROUTE_KM = 100;

export type BrowserMode = "hub" | "route";

export type Quote = { kind: "route"; quote: RouteQuote } | { kind: "hub"; quote: HubQuote };

export type QuoteState = { status: "loading" } | { status: "ready"; value: Quote } | { status: "error"; error: ApiError };

export type SortKey = "passengers" | "distance";

/** "Categories 1–8": a hub accepts aircraft of category 1 up to its runway category (frozen contract). */
export function acceptedCategoriesText(runwayCategory: number): string {
  return runwayCategory <= 1 ? "Category 1" : `Categories 1–${runwayCategory}`;
}

/** The route quote's distance, once known. */
export function quotedDistance(state: QuoteState | undefined): number | null {
  return state?.status === "ready" && state.value.kind === "route" ? state.value.quote.distanceKm : null;
}

export interface AvailabilityContext {
  mode: BrowserMode;
  /** Route mode: the hub the route would start at. */
  originIata: string | null;
  /** Hub mode: airports where the player already has a hub (or is buying one). */
  ownedHubIatas: ReadonlySet<string>;
  /** Route mode: destinations already flown (or requested) from the origin. */
  servedIatas: ReadonlySet<string>;
  quotes: Readonly<Record<string, QuoteState>>;
}

/** Why an airport row cannot be chosen, in plain words; null when it can. */
export function unavailableReason(airport: MarketAirport, ctx: AvailabilityContext): string | null {
  if (ctx.mode === "hub") {
    return ctx.ownedHubIatas.has(airport.iata) ? "Already one of your hubs" : null;
  }
  if (airport.iata === ctx.originIata) return "This is your hub";
  if (ctx.servedIatas.has(airport.iata)) return `You already fly ${ctx.originIata} – ${airport.iata}`;
  const state = ctx.quotes[airport.iata];
  const distance = quotedDistance(state);
  const tooCloseError = state?.status === "error" && state.error.code === NETWORK_ERRORS.tooClose;
  if (tooCloseError || (distance !== null && distance < MIN_ROUTE_KM)) return `Closer than ${MIN_ROUTE_KM} km to ${ctx.originIata}`;
  return null;
}

/**
 * Busiest first, or nearest first (route mode). Airports without a quoted distance yet go last,
 * busiest first among themselves. Ties keep the server's order.
 */
export function sortAirports(airports: readonly MarketAirport[], by: SortKey, quotes: Readonly<Record<string, QuoteState>>): MarketAirport[] {
  const byPassengers = (a: MarketAirport, b: MarketAirport) => b.annualPassengers - a.annualPassengers;
  if (by === "passengers") return [...airports].sort(byPassengers);
  return [...airports].sort((a, b) => {
    const da = quotedDistance(quotes[a.iata]);
    const db = quotedDistance(quotes[b.iata]);
    if (da === null && db === null) return byPassengers(a, b);
    if (da === null) return 1;
    if (db === null) return -1;
    return da - db;
  });
}
