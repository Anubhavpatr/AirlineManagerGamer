import { useCallback, useEffect, useState } from "react";
import { getHomeDashboard, HomeDashboardV1 } from "../api/homeApi";
import { loadWhenReady, RetryOptions } from "./loadWhenReady";
import { hasRouteExpectation, meetsRouteExpectation, RouteExpectation } from "./routeExpectation";

export type HomeState =
  | { status: "loading" }
  | { status: "ready"; dashboard: HomeDashboardV1 }
  | { status: "error"; message: string };

const DEFAULT_RETRY: Pick<RetryOptions, "attempts" | "delayMs"> = { attempts: 20, delayMs: 500 };
/** Waiting for a just-made route change: the projection lags < 1 s, so poll faster and stop sooner. */
const EXPECTATION_RETRY: Pick<RetryOptions, "attempts" | "delayMs"> = { attempts: 10, delayMs: 300 };

/**
 * The one data source of the Home page. Widgets get slices of it as props. With a route
 * expectation, it reloads until the dashboard shows those changes (or the attempts run out, then
 * the latest dashboard is shown as is).
 */
export function useHomeDashboard(routeExpectation: RouteExpectation | null = null): HomeState & { reload: () => void } {
  const [state, setState] = useState<HomeState>({ status: "loading" });
  const [generation, setGeneration] = useState(0);

  useEffect(() => {
    let cancelled = false;
    setState({ status: "loading" });
    const options: RetryOptions = hasRouteExpectation(routeExpectation)
      ? { ...EXPECTATION_RETRY, isFresh: (d) => meetsRouteExpectation(d, routeExpectation) }
      : DEFAULT_RETRY;
    loadWhenReady(getHomeDashboard, options)
      .then((dashboard) => !cancelled && setState({ status: "ready", dashboard }))
      .catch((e: unknown) => {
        if (cancelled) return;
        const message = e instanceof Error ? e.message : "Could not load your dashboard.";
        setState({ status: "error", message });
      });
    return () => {
      cancelled = true;
    };
  }, [generation, routeExpectation]);

  const reload = useCallback(() => setGeneration((g) => g + 1), []);
  return { ...state, reload };
}
