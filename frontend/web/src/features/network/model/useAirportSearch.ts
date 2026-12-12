import { useEffect, useRef, useState } from "react";
import { useQuery } from "@tanstack/react-query";
import { ApiError } from "../../../shared/api/ApiError";
import { STALE_TIME } from "../../../shared/query/queryClient";
import { Airport, AIRPORT_SEARCH_MAX, searchAirports } from "../api/worldApi";
import { worldKeys } from "./queryKeys";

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

const NONE: Airport[] = [];

/**
 * Search-as-you-type against the world API (retired form only): the query waits `debounceMs` after
 * the last keystroke, then one `useQuery` per search text (cached, reference data). An answer to a
 * text that has since changed is never shown. Below SEARCH_MIN_CHARS nothing is sent.
 */
export function useAirportSearch(debounceMs = 250): AirportSearch {
  const [query, setQuery] = useState("");
  const q = query.trim().slice(0, AIRPORT_SEARCH_MAX);
  const [debounced, setDebounced] = useState("");
  const lastShown = useRef<Airport[]>(NONE);

  useEffect(() => {
    const timer = setTimeout(() => setDebounced(q), debounceMs);
    return () => clearTimeout(timer);
  }, [q, debounceMs]);

  const settled = debounced === q && q.length >= SEARCH_MIN_CHARS;
  const search = useQuery({
    queryKey: worldKeys.search(debounced),
    queryFn: () => searchAirports(debounced),
    enabled: settled,
    staleTime: STALE_TIME.reference
  });

  let result: Omit<AirportSearch, "query" | "setQuery">;
  if (q.length < SEARCH_MIN_CHARS) result = { status: "idle", airports: NONE, message: null };
  else if (settled && search.data) result = { status: "ready", airports: search.data, message: null };
  else if (settled && search.isError && !search.isFetching) {
    result = { status: "error", airports: NONE, message: search.error instanceof ApiError ? search.error.detail : "Airport search failed." };
  } else result = { status: "loading", airports: lastShown.current, message: null };
  if (result.status !== "loading") lastShown.current = result.airports;

  return { query, setQuery, ...result };
}
