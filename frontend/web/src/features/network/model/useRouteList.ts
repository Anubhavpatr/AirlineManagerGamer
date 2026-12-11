import { useCallback, useEffect, useState } from "react";
import { listRoutes, RouteView } from "../api/networkApi";

/**
 * The player's routes, read once (and on `reload`), for pages that only need to know which pairs
 * are taken. Null until loaded or when the read failed: the server's `network.route_exists` is the
 * backstop then.
 */
export function useRouteList(): { routes: RouteView[] | null; reload: () => void } {
  const [routes, setRoutes] = useState<RouteView[] | null>(null);
  const [generation, setGeneration] = useState(0);

  useEffect(() => {
    let cancelled = false;
    listRoutes()
      .then((r) => !cancelled && setRoutes(r))
      .catch(() => !cancelled && setRoutes(null));
    return () => {
      cancelled = true;
    };
  }, [generation]);

  const reload = useCallback(() => setGeneration((g) => g + 1), []);
  return { routes, reload };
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
