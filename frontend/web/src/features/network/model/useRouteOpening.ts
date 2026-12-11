import { useCallback, useEffect, useRef, useState } from "react";
import { ApiError } from "../../../shared/api/ApiError";
import { getRoute, openRoute, OpenRouteAccepted, RouteView } from "../api/networkApi";
import { DEFAULT_POLL, pollRoute, PollOptions } from "./pollRoute";

export type OpeningState =
  | { status: "idle" }
  | { status: "sending" }
  | { status: "pending"; accepted: OpenRouteAccepted; slow: boolean }
  | { status: "settled"; accepted: OpenRouteAccepted; route: RouteView }
  | { status: "error"; error: ApiError };

export interface UseRouteOpening {
  state: OpeningState;
  open: (from: string, to: string) => Promise<void>;
  recheck: () => void;
  /** Back to idle, e.g. when another destination is chosen. */
  reset: () => void;
}

type PollTuning = Pick<PollOptions, "intervalMs" | "timeoutMs">;

/**
 * Opens one route from the route flow: `POST /routes` (202), then the existing `pollRoute` until
 * the wallet has answered. Leaving the page or calling `reset` stops polling.
 */
export function useRouteOpening(poll: PollTuning = DEFAULT_POLL): UseRouteOpening {
  const [state, setState] = useState<OpeningState>({ status: "idle" });
  const [round, setRound] = useState(0);
  const controller = useRef<AbortController | null>(null);
  const { intervalMs, timeoutMs } = poll;

  useEffect(() => () => controller.current?.abort(), []);

  const accepted = state.status === "pending" && !state.slow ? state.accepted : null;
  useEffect(() => {
    if (!accepted) return;
    const c = new AbortController();
    controller.current = c;
    pollRoute(accepted.routeId, getRoute, { intervalMs, timeoutMs, signal: c.signal }).then((outcome) => {
      if (outcome.kind === "aborted") return;
      if (outcome.kind === "timeout") setState({ status: "pending", accepted, slow: true });
      else setState({ status: "settled", accepted, route: outcome.route });
    });
    return () => c.abort();
  }, [accepted, round, intervalMs, timeoutMs]);

  const open = useCallback(async (from: string, to: string) => {
    setState({ status: "sending" });
    try {
      const result = await openRoute({ from, to });
      setState({ status: "pending", accepted: result, slow: false });
    } catch (e) {
      setState({ status: "error", error: e instanceof ApiError ? e : new ApiError(0, "client.unexpected", "Could not open the route.") });
    }
  }, []);

  const recheck = useCallback(() => {
    setState((s) => (s.status === "pending" ? { ...s, slow: false } : s));
    setRound((r) => r + 1);
  }, []);

  const reset = useCallback(() => {
    controller.current?.abort();
    setState({ status: "idle" });
  }, []);

  return { state, open, recheck, reset };
}
