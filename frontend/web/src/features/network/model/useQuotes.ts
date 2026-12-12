import { useCallback, useRef } from "react";
import { useQueries, useQueryClient } from "@tanstack/react-query";
import { ApiError, isApiError, toApiError } from "../../../shared/api/ApiError";
import { STALE_TIME } from "../../../shared/query/queryClient";
import { NETWORK_ERRORS, quoteHub, quoteRoute } from "../api/networkApi";
import { MarketAirport } from "../api/worldApi";
import { BrowserMode, Quote, QuoteState } from "./market";
import { networkKeys } from "./queryKeys";

/** Quote requests in flight at once when a country opens. */
export const QUOTE_CONCURRENCY = 4;

export interface UseQuotes {
  /** By IATA code; airports that are skipped (or not quoted yet) are absent. */
  quotes: Readonly<Record<string, QuoteState>>;
  /** Forget every quote and ask again (after buying a hub or opening a route, prices move). */
  invalidate: () => void;
}

/**
 * A quote, or the server's `network.too_close`: that answer will not change, so it is cached like a
 * price. Every other error is thrown (not cached: asked again on the next mount).
 */
type QuoteOutcome = { ok: true; quote: Quote } | { ok: false; error: ApiError };

/** Runs at most `max` tasks at once; the rest wait in order. A task whose query was cancelled while waiting is dropped. */
export function createLimiter(max: number) {
  let active = 0;
  const waiting: Array<() => void> = [];
  return async function run<T>(signal: AbortSignal, task: () => Promise<T>): Promise<T> {
    if (active < max) active++;
    else await new Promise<void>((resolve) => waiting.push(resolve)); // the finished task hands over its slot
    try {
      if (signal.aborted) throw new DOMException("The quote is no longer needed.", "AbortError");
      return await task();
    } finally {
      const next = waiting.shift();
      if (next) next();
      else active--;
    }
  };
}

async function fetchQuote(mode: BrowserMode, origin: string, iata: string): Promise<QuoteOutcome> {
  try {
    const quote: Quote = mode === "hub" ? { kind: "hub", quote: await quoteHub(iata) } : { kind: "route", quote: await quoteRoute(origin, iata) };
    return { ok: true, quote };
  } catch (e) {
    if (isApiError(e, NETWORK_ERRORS.tooClose)) return { ok: false, error: e };
    throw e;
  }
}

function toState(data: QuoteOutcome | undefined, error: Error | null): QuoteState {
  if (data) return data.ok ? { status: "ready", value: data.quote } : { status: "error", error: data.error };
  if (error) return { status: "error", error: toApiError(error, "Could not get a price.") };
  return { status: "loading" };
}

/**
 * One server quote per airport row (`useQueries`): the hub price in hub mode, the route price from
 * `origin` in route mode. Requests run at most QUOTE_CONCURRENCY at a time; a row the player has
 * left is cancelled while it waits. Answers are cached per airport (and origin) for
 * `STALE_TIME.quote`. The browser never computes a price itself.
 */
export function useQuotes(mode: BrowserMode, origin: string | null, airports: readonly MarketAirport[] | null, skip: ReadonlySet<string>): UseQuotes {
  const queryClient = useQueryClient();
  const limiter = useRef(createLimiter(QUOTE_CONCURRENCY));
  const active = airports !== null && (mode === "hub" || origin !== null);
  const wanted = active ? airports.map((a) => a.iata).filter((iata) => !skip.has(iata)) : [];
  const from = origin ?? "";

  const results = useQueries({
    queries: wanted.map((iata) => ({
      queryKey: mode === "hub" ? networkKeys.hubs.quote(iata) : networkKeys.routes.quote(from, iata),
      queryFn: ({ signal }: { signal: AbortSignal }) => limiter.current(signal, () => fetchQuote(mode, from, iata)),
      staleTime: STALE_TIME.quote
    }))
  });

  const quotes: Record<string, QuoteState> = {};
  wanted.forEach((iata, i) => {
    quotes[iata] = toState(results[i]!.data, results[i]!.error);
  });

  const invalidate = useCallback(() => {
    // Reset, not just invalidate: a moved price shows "loading" again rather than the old number.
    void queryClient.resetQueries({ queryKey: networkKeys.hubs.quotes() });
    void queryClient.resetQueries({ queryKey: networkKeys.routes.quotes() });
  }, [queryClient]);

  return { quotes, invalidate };
}
