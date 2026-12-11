import { useCallback, useEffect, useState } from "react";
import { ApiError } from "../../../shared/api/ApiError";
import { listRoutes, RouteView } from "../../network/api/networkApi";
import { errorMessage } from "./messages";

export type ActiveRoutesState =
  | { status: "loading" }
  | { status: "ready"; routes: RouteView[] }
  | { status: "error"; message: string };

/**
 * The player's ACTIVE routes, read through the network slice's own API client (network-service owns
 * routes; fleet only picks one). Sorted by origin, then destination, for a stable picker.
 */
export function useActiveRoutes(): { state: ActiveRoutesState; reload: () => void } {
  const [state, setState] = useState<ActiveRoutesState>({ status: "loading" });
  const [generation, setGeneration] = useState(0);

  useEffect(() => {
    let cancelled = false;
    setState({ status: "loading" });
    listRoutes()
      .then((routes) => {
        if (cancelled) return;
        const active = routes
          .filter((r) => r.status === "ACTIVE")
          .sort((a, b) => a.from.localeCompare(b.from) || a.to.localeCompare(b.to));
        setState({ status: "ready", routes: active });
      })
      .catch((e: unknown) => {
        if (cancelled) return;
        const error = e instanceof ApiError ? e : new ApiError(0, "client.unexpected", "Could not load your routes.");
        setState({ status: "error", message: errorMessage(error) });
      });
    return () => {
      cancelled = true;
    };
  }, [generation]);

  const reload = useCallback(() => setGeneration((g) => g + 1), []);
  return { state, reload };
}
