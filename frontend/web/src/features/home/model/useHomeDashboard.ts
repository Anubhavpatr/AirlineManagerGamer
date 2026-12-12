import { useCallback, useRef } from "react";
import { useQuery } from "@tanstack/react-query";
import { isApiError, toApiError } from "../../../shared/api/ApiError";
import { retryDelay, useRetryRule } from "../../../shared/query/queryClient";
import { getHomeDashboard, HomeDashboardV1, NOT_READY } from "../api/homeApi";
import { homeKeys } from "./queryKeys";
import { hasRouteExpectation, meetsRouteExpectation, RouteExpectation } from "./routeExpectation";

export type HomeState =
  | { status: "loading" }
  | { status: "ready"; dashboard: HomeDashboardV1 }
  | { status: "error"; message: string };

export interface ReadTuning {
  /** Reads before settling for what there is. */
  attempts: number;
  /** Pause between two reads while not ready / partial / not yet fresh. */
  delayMs: number;
}

export const DEFAULT_RETRY: ReadTuning = { attempts: 20, delayMs: 500 };
/** Waiting for a just-made route change: the projection lags < 1 s, so poll faster and stop sooner. */
export const EXPECTATION_RETRY: ReadTuning = { attempts: 10, delayMs: 300 };

/** Player and wallet have both been projected. */
export function isComplete(dashboard: HomeDashboardV1): boolean {
  return dashboard.player !== null && dashboard.wallet !== null;
}

const isNotReady = (error: unknown) => isApiError(error, NOT_READY);

/**
 * The one data source of the Home page; widgets get slices of it as props. The dashboard is built
 * asynchronously from events, so right after registration it is first `404 home.not_ready`, then
 * partial (player or wallet null). This reads again every `delayMs` (React Query `retry` for
 * not-ready, `refetchInterval` for partial) until it is complete, and, with a route expectation,
 * until it shows those route changes too: the stop condition. After `attempts` reads the latest
 * dashboard is shown as it is (or the not-ready error, if nothing ever arrived). Any other error
 * follows the client's retry rule and is shown with a retry button.
 */
export function useHomeDashboard(routeExpectation: RouteExpectation | null = null): HomeState & { reload: () => void } {
  const expecting = hasRouteExpectation(routeExpectation);
  const { attempts, delayMs } = expecting ? EXPECTATION_RETRY : DEFAULT_RETRY;
  const isFresh = (d: HomeDashboardV1) => isComplete(d) && (!expecting || meetsRouteExpectation(d, routeExpectation));

  /** Reads since this page (or the last reload) started waiting. */
  const reads = useRef(0);
  const exhausted = () => reads.current >= attempts;

  const retry = useRetryRule((_count, error) => (isNotReady(error) ? !exhausted() : undefined));
  const query = useQuery({
    queryKey: homeKeys.dashboard(),
    queryFn: () => {
      reads.current++;
      return getHomeDashboard();
    },
    retry,
    retryDelay: (attempt, error) => (isNotReady(error) ? delayMs : retryDelay(attempt)),
    refetchInterval: (q) => {
      const data = q.state.data;
      return data && !isFresh(data) && !exhausted() ? delayMs : false;
    }
  });

  const { refetch } = query;
  const reload = useCallback(() => {
    reads.current = 0;
    void refetch();
  }, [refetch]);

  let state: HomeState;
  const data = query.data;
  if (data && (isFresh(data) || (exhausted() && !query.isFetching))) state = { status: "ready", dashboard: data };
  else if (data || query.isPending || query.isFetching) state = { status: "loading" };
  else state = { status: "error", message: toApiError(query.error, "Could not load your dashboard.").detail };

  return { ...state, reload };
}
