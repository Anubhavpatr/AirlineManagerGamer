import { useCallback, useEffect, useRef, useState } from "react";
import { ApiError, isApiError } from "../../../shared/api/ApiError";
import { NETWORK_ERRORS, quoteHub, quoteRoute } from "../api/networkApi";
import { MarketAirport } from "../api/worldApi";
import { BrowserMode, Quote, QuoteState } from "./market";

/** Quote requests in flight at once when a country opens. */
export const QUOTE_CONCURRENCY = 4;

export interface UseQuotes {
  /** By IATA code; airports that are skipped (or not quoted yet) are absent. */
  quotes: Readonly<Record<string, QuoteState>>;
  /** Forget every quote and ask again (after buying a hub or opening a route, prices move). */
  invalidate: () => void;
}

async function fetchQuote(mode: BrowserMode, origin: string | null, iata: string): Promise<Quote> {
  if (mode === "hub") return { kind: "hub", quote: await quoteHub(iata) };
  return { kind: "route", quote: await quoteRoute(origin ?? "", iata) };
}

/** A too-close answer will not change, so it is cached like a price; other errors are asked again next time. */
const cacheable = (state: QuoteState) => state.status === "ready" || isApiError(state.status === "error" ? state.error : null, NETWORK_ERRORS.tooClose);

/**
 * One server quote per airport row: the hub price in hub mode, the route price from `origin` in
 * route mode. Requests run at most QUOTE_CONCURRENCY at a time; answers for an origin or a
 * country the player has left are dropped. The browser never computes a price itself.
 */
export function useQuotes(mode: BrowserMode, origin: string | null, airports: readonly MarketAirport[] | null, skip: ReadonlySet<string>): UseQuotes {
  const [quotes, setQuotes] = useState<Readonly<Record<string, QuoteState>>>({});
  const [generation, setGeneration] = useState(0);
  const cache = useRef(new Map<string, QuoteState>());
  const skipKey = [...skip].sort().join(",");

  useEffect(() => {
    if (!airports || (mode === "route" && !origin)) {
      setQuotes({});
      return;
    }
    const skipped = new Set(skipKey ? skipKey.split(",") : []);
    const wanted = airports.map((a) => a.iata).filter((iata) => !skipped.has(iata));
    const key = (iata: string) => `${mode}|${origin ?? ""}|${iata}`;
    const initial: Record<string, QuoteState> = {};
    const queue: string[] = [];
    for (const iata of wanted) {
      const cached = cache.current.get(key(iata));
      if (cached) initial[iata] = cached;
      else {
        initial[iata] = { status: "loading" };
        queue.push(iata);
      }
    }
    setQuotes(initial);

    let cancelled = false;
    async function worker() {
      while (!cancelled && queue.length > 0) {
        const iata = queue.shift()!;
        let state: QuoteState;
        try {
          state = { status: "ready", value: await fetchQuote(mode, origin, iata) };
        } catch (e) {
          state = { status: "error", error: e instanceof ApiError ? e : new ApiError(0, "client.unexpected", "Could not get a price.") };
        }
        if (cacheable(state)) cache.current.set(key(iata), state);
        if (!cancelled) setQuotes((q) => ({ ...q, [iata]: state }));
      }
    }
    for (let i = 0; i < Math.min(QUOTE_CONCURRENCY, queue.length); i++) void worker();
    return () => {
      cancelled = true;
    };
  }, [mode, origin, airports, skipKey, generation]);

  const invalidate = useCallback(() => {
    cache.current.clear();
    setGeneration((g) => g + 1);
  }, []);

  return { quotes, invalidate };
}
