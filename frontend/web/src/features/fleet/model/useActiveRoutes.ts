import { useCallback, useMemo } from "react";
import { useQuery } from "@tanstack/react-query";
import { toApiError } from "../../../shared/api/ApiError";
import { listRoutes, RouteView } from "../../network/api/networkApi";
import { networkKeys } from "../../network/model/queryKeys";
import { errorMessage } from "./messages";

export type ActiveRoutesState =
  | { status: "loading" }
  | { status: "ready"; routes: RouteView[] }
  | { status: "error"; message: string };

/** ACTIVE routes only, sorted by origin, then destination, for a stable picker. */
function activeSorted(routes: RouteView[]): RouteView[] {
  return routes.filter((r) => r.status === "ACTIVE").sort((a, b) => a.from.localeCompare(b.from) || a.to.localeCompare(b.to));
}

/**
 * The player's ACTIVE routes: the network slice's cached route list (network-service owns routes;
 * fleet only picks one), read through its own api client and query key. `state` keeps its identity
 * while nothing changes.
 */
export function useActiveRoutes(): { state: ActiveRoutesState; reload: () => void } {
  const query = useQuery({ queryKey: networkKeys.routes.list(), queryFn: listRoutes, select: activeSorted });
  const { data, error, isError, isFetching } = query;

  const state = useMemo<ActiveRoutesState>(() => {
    if (data) return { status: "ready", routes: data };
    if (isError && !isFetching) return { status: "error", message: errorMessage(toApiError(error, "Could not load your routes.")) };
    return { status: "loading" };
  }, [data, error, isError, isFetching]);

  const { refetch } = query;
  const reload = useCallback(() => void refetch(), [refetch]);
  return { state, reload };
}
