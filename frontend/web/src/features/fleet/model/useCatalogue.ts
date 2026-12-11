import { useCallback, useEffect, useState } from "react";
import { ApiError } from "../../../shared/api/ApiError";
import { AircraftModel, listModels } from "../api/fleetApi";
import { errorMessage } from "./messages";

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
 * The aircraft catalogue, optionally for one route (`?routeId=`), so each model says whether it
 * fits and how many round trips a week it can fly there. An answer for an older route is dropped.
 * With `enabled` false nothing is loaded (state "idle"), e.g. while a dialog is closed.
 */
export function useCatalogue(routeId: string | null, enabled = true): UseCatalogue {
  const [state, setState] = useState<CatalogueState>({ status: enabled ? "loading" : "idle" });
  const [generation, setGeneration] = useState(0);

  useEffect(() => {
    if (!enabled) {
      setState({ status: "idle" });
      return;
    }
    let cancelled = false;
    setState({ status: "loading" });
    listModels(routeId)
      .then((models) => {
        if (!cancelled) setState({ status: "ready", models });
      })
      .catch((e: unknown) => {
        if (cancelled) return;
        const error = e instanceof ApiError ? e : new ApiError(0, "client.unexpected", "Could not load the aircraft catalogue.");
        setState({ status: "error", message: errorMessage(error) });
      });
    return () => {
      cancelled = true;
    };
  }, [routeId, enabled, generation]);

  const reload = useCallback(() => setGeneration((g) => g + 1), []);
  return { state, routeId, reload };
}
