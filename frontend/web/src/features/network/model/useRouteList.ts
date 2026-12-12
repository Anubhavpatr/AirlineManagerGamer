import { useCallback } from "react";
import { useQuery } from "@tanstack/react-query";
import { listRoutes, RouteView } from "../api/networkApi";
import { networkKeys } from "./queryKeys";

/**
 * The player's routes (the same cached list as the Network page), for pages that only need to
 * know which pairs are taken. Null until loaded or when the read failed: the server's
 * `network.route_exists` is the backstop then.
 */
export function useRouteList(): { routes: RouteView[] | null; reload: () => void } {
  const query = useQuery({ queryKey: networkKeys.routes.list(), queryFn: listRoutes });
  const { refetch } = query;
  const reload = useCallback(() => void refetch(), [refetch]);
  return { routes: query.isError ? null : (query.data ?? null), reload };
}

/** Airports linked to `hubIata` by a route that is ACTIVE or still being paid, in either direction. */
export function servedFrom(routes: readonly RouteView[] | null, hubIata: string | null): Set<string> {
  const served = new Set<string>();
  if (!routes || !hubIata) return served;
  for (const r of routes) {
    if (r.status !== "ACTIVE" && r.status !== "PENDING_PAYMENT") continue;
    if (r.from === hubIata) served.add(r.to);
    else if (r.to === hubIata) served.add(r.from);
  }
  return served;
}
