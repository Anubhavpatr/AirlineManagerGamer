import { useCallback, useEffect, useState } from "react";
import { getHomeDashboard, HomeDashboardV1 } from "../api/homeApi";
import { loadWhenReady } from "./loadWhenReady";

export type HomeState =
  | { status: "loading" }
  | { status: "ready"; dashboard: HomeDashboardV1 }
  | { status: "error"; message: string };

/** The one data source of the Home page. Widgets get slices of it as props. */
export function useHomeDashboard(): HomeState & { reload: () => void } {
  const [state, setState] = useState<HomeState>({ status: "loading" });
  const [generation, setGeneration] = useState(0);

  useEffect(() => {
    let cancelled = false;
    setState({ status: "loading" });
    loadWhenReady(getHomeDashboard, { attempts: 20, delayMs: 500 })
      .then((dashboard) => !cancelled && setState({ status: "ready", dashboard }))
      .catch((e: unknown) => {
        if (cancelled) return;
        const message = e instanceof Error ? e.message : "Could not load your dashboard.";
        setState({ status: "error", message });
      });
    return () => {
      cancelled = true;
    };
  }, [generation]);

  const reload = useCallback(() => setGeneration((g) => g + 1), []);
  return { ...state, reload };
}
