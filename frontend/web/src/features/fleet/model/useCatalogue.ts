import { useCallback, useMemo } from "react";
import { useQuery } from "@tanstack/react-query";
import { toApiError } from "../../../shared/api/ApiError";
import { STALE_TIME } from "../../../shared/query/queryClient";
import { AircraftModel, listModels } from "../api/fleetApi";
import { errorMessage } from "./messages";
import { fleetKeys } from "./queryKeys";

export type CatalogueState =
  | { status: "idle" }
  | { status: "loading" }
  | { status: "ready"; models: AircraftModel[] }
  | { status: "error"; message: string };

export interface UseCatalogue {
  state: CatalogueState;
  /** The route the models were loaded for (fits / maxWeeklyRotations refer to it), or null. */
  routeId: string | null;
  reload: () => void;
}

/**
 * The aircraft catalogue (`useQuery`, cached per route for `STALE_TIME.catalogue`), optionally for
 * one route (`?routeId=`), so each model says whether it fits and how many round trips a week it can
 * fly there. With `enabled` false nothing is loaded (state "idle"), e.g. while a dialog is closed.
 * `state` keeps its identity while nothing changes (pages run effects on it).
 */
export function useCatalogue(routeId: string | null, enabled = true): UseCatalogue {
  const query = useQuery({
    queryKey: fleetKeys.models(routeId),
    queryFn: () => listModels(routeId),
    enabled,
    staleTime: STALE_TIME.catalogue
  });
  const { data, error, isError, isFetching } = query;

  const state = useMemo<CatalogueState>(() => {
    if (!enabled) return { status: "idle" };
    if (data) return { status: "ready", models: data };
    if (isError && !isFetching) return { status: "error", message: errorMessage(toApiError(error, "Could not load the aircraft catalogue.")) };
    return { status: "loading" };
  }, [enabled, data, error, isError, isFetching]);

  const { refetch } = query;
  const reload = useCallback(() => void refetch(), [refetch]);
  return { state, routeId, reload };
}
