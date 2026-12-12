import { QueryClient, useQueryClient } from "@tanstack/react-query";
import { ApiContractError, ApiError } from "../api/ApiError";

/** Retries after the first failure of a read, for network errors and 5xx only. */
export const MAX_RETRIES = 2;

/**
 * The default retry rule: a 4xx is the server's answer and will not change, and a contract
 * mismatch will not fix itself; a network error (status 0) or a 5xx may, so it is tried again up
 * to MAX_RETRIES times. Anything that is not an ApiError is a bug in our code: not retried.
 */
export function shouldRetry(failureCount: number, error: unknown): boolean {
  if (!(error instanceof ApiError) || error instanceof ApiContractError) return false;
  return (error.status === 0 || error.status >= 500) && failureCount < MAX_RETRIES;
}

/** 1 s, 2 s, 4 s … capped at 8 s. */
export function retryDelay(attempt: number): number {
  return Math.min(1000 * 2 ** attempt, 8000);
}

/**
 * How long an answer counts as fresh, per kind of data. Fresh data is shown without asking again;
 * stale data is shown and re-read in the background on the next mount.
 */
export const STALE_TIME = {
  /** Read models and saga-driven lists: change behind our back, always re-read on mount. */
  live: 0,
  /** The player's own profile: changes only through this client. */
  profile: 30_000,
  /** Server quotes: change when the player buys a hub or opens a route (both reset them). */
  quote: 60_000,
  /** The aircraft catalogue. */
  catalogue: 5 * 60_000,
  /** World reference data (continents, countries, airports): fixed for the life of the app. */
  reference: Infinity
} as const;

export interface QueryClientOptions {
  /** Tests switch retries off so a failure shows at once. */
  retry?: boolean;
}

/**
 * The app's one QueryClient (created in main.tsx; tests make a fresh one each). Window-focus
 * refetching is off: screens re-read when they mount or poll, as they did before React Query.
 */
export function createQueryClient({ retry = true }: QueryClientOptions = {}): QueryClient {
  return new QueryClient({
    defaultOptions: {
      queries: {
        retry: retry ? shouldRetry : false,
        retryDelay,
        staleTime: STALE_TIME.live,
        refetchOnWindowFocus: false
      },
      mutations: { retry: false }
    }
  });
}

/**
 * A retry rule for one query that handles some errors itself (e.g. "not ready yet, try again")
 * and leaves every other error to the client's default rule. Returns undefined from `special` to
 * defer to the default.
 */
export function useRetryRule(special: (failureCount: number, error: unknown) => boolean | undefined) {
  const fallback = useQueryClient().getDefaultOptions().queries?.retry;
  return (failureCount: number, error: Error): boolean => {
    const decided = special(failureCount, error);
    if (decided !== undefined) return decided;
    if (typeof fallback === "function") return fallback(failureCount, error);
    if (typeof fallback === "number") return failureCount < fallback;
    return fallback === true;
  };
}
