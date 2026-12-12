import { useCallback } from "react";
import { useMutation, useMutationState, useQuery, useQueryClient } from "@tanstack/react-query";
import { ApiError, toApiError } from "../../../shared/api/ApiError";
import { STALE_TIME } from "../../../shared/query/queryClient";
import { getHomeDashboard } from "../../home/api/homeApi";
import { homeKeys } from "../../home/model/queryKeys";
import { DailyResult, Fares, listResults, listRouteMarkets, RouteMarket, setFares } from "../api/operationsApi";
import { GameClockReading } from "./fares";
import { operationsKeys, operationsMutations } from "./queryKeys";

export type Loadable<T> = { status: "loading" } | { status: "ready"; data: T } | { status: "error"; error: ApiError; reload: () => void };

function loadable<T>(query: { isPending: boolean; isError: boolean; data: T | undefined; error: unknown; refetch: () => unknown }, fallback: string): Loadable<T> {
  if (query.isPending) return { status: "loading" };
  if (query.isError || query.data === undefined) return { status: "error", error: toApiError(query.error, fallback), reload: () => void query.refetch() };
  return { status: "ready", data: query.data };
}

/** The open routes' markets (a read model: re-read on every mount). */
export function useRouteMarkets(): Loadable<RouteMarket[]> {
  const query = useQuery({ queryKey: operationsKeys.routes.list(), queryFn: () => listRouteMarkets(), staleTime: STALE_TIME.live });
  return loadable(query, "Could not load your routes' markets.");
}

/** The last `days` game days of results, newest first. */
export function useResults(days = 7): Loadable<DailyResult[]> {
  const query = useQuery({ queryKey: operationsKeys.results.list(days), queryFn: () => listResults(days), staleTime: STALE_TIME.live });
  return loadable(query, "Could not load the daily results.");
}

interface FaresVariables {
  routeId: string;
  fares: Fares;
}

export interface UseSetFares {
  /** Resolves to the server's rejection, or null once saved. */
  save: (routeId: string, fares: Fares) => Promise<ApiError | null>;
  /** Routes with a fare change in flight. */
  saving: ReadonlySet<string>;
}

/**
 * `PUT /routes/{id}/fares`. The answer replaces the route in the market list, and every route key is
 * marked stale (`refetchType: "none"`: the next mount re-reads, nothing re-reads under the player).
 */
export function useSetFares(): UseSetFares {
  const queryClient = useQueryClient();
  const { mutateAsync } = useMutation({
    mutationKey: operationsMutations.setFares,
    mutationFn: (v: FaresVariables) => setFares(v.routeId, v.fares),
    onSuccess: (market) => {
      queryClient.setQueryData<RouteMarket[]>(operationsKeys.routes.list(), (list) => list?.map((m) => (m.routeId === market.routeId ? market : m)));
      void queryClient.invalidateQueries({ queryKey: operationsKeys.routes.all, refetchType: "none" });
    }
  });
  const inFlight = useMutationState({
    filters: { mutationKey: operationsMutations.setFares, status: "pending" },
    select: (m) => (m.state.variables as FaresVariables | undefined)?.routeId
  });
  const save = useCallback(
    (routeId: string, fares: Fares) =>
      mutateAsync({ routeId, fares }).then(
        () => null,
        (error: unknown) => toApiError(error, "Could not change the fares.")
      ),
    [mutateAsync]
  );
  return { save, saving: new Set(inFlight.filter((id): id is string => id !== undefined)) };
}

/**
 * Home's game clock (Home's key and api: the same cache entry the Home page reads), for showing
 * the fare cooldown in game time. Null while unknown: the server's 409 then decides (decision 4).
 */
export function useGameClock(): GameClockReading | null {
  const query = useQuery({ queryKey: homeKeys.dashboard(), queryFn: () => getHomeDashboard(), retry: false });
  const gameTime = query.data?.gameTime ?? null;
  return gameTime ? { now: gameTime.now, speed: gameTime.speed, receivedAt: query.dataUpdatedAt } : null;
}
