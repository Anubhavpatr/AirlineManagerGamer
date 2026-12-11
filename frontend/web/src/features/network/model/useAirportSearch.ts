import { useEffect, useState } from "react";
import { ApiError } from "../../../shared/api/ApiError";
import { Airport, AIRPORT_SEARCH_MAX, searchAirports } from "../api/worldApi";

export const SEARCH_MIN_CHARS = 2;

export type SearchStatus = "idle" | "loading" | "ready" | "error";

export interface AirportSearch {
  query: string;
  setQuery: (query: string) => void;
  status: SearchStatus;
  /** Results of the latest finished search for the current query. */
  airports: Airport[];
  message: string | null;
}

/**
 * Search-as-you-type against the world API: waits `debounceMs` after the last keystroke and
 * ignores answers to queries that have since changed. Below SEARCH_MIN_CHARS nothing is sent.
 */
export function useAirportSearch(debounceMs = 250): AirportSearch {
  const [query, setQuery] = useState("");
  const [result, setResult] = useState<Omit<AirportSearch, "query" | "setQuery">>({ status: "idle", airports: [], message: null });

  useEffect(() => {
    const q = query.trim().slice(0, AIRPORT_SEARCH_MAX);
    if (q.length < SEARCH_MIN_CHARS) {
      setResult({ status: "idle", airports: [], message: null });
      return;
    }
    let cancelled = false;
    setResult((r) => ({ ...r, status: "loading", message: null }));
    const timer = setTimeout(() => {
      searchAirports(q)
        .then((airports) => !cancelled && setResult({ status: "ready", airports, message: null }))
        .catch((e: unknown) => {
          if (cancelled) return;
          const message = e instanceof ApiError ? e.detail : "Airport search failed.";
          setResult({ status: "error", airports: [], message });
        });
    }, debounceMs);
    return () => {
      cancelled = true;
      clearTimeout(timer);
    };
  }, [query, debounceMs]);

  return { query, setQuery, ...result };
}
