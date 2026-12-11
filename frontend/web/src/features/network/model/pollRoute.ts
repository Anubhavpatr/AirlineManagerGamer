import { RouteView } from "../api/networkApi";
import { isSettled } from "./messages";

export interface PollOptions {
  /** Pause between two reads. */
  intervalMs: number;
  /** Give up after this long; the route may still settle later on the server. */
  timeoutMs: number;
  /** Stops polling without a result (page left, route closed by hand…). */
  signal?: AbortSignal;
  /** Every route read, settled or not, so the list can show the freshest copy. */
  onUpdate?: (route: RouteView) => void;
}

export type PollOutcome = { kind: "settled"; route: RouteView } | { kind: "timeout" } | { kind: "aborted" };

export const DEFAULT_POLL: Pick<PollOptions, "intervalMs" | "timeoutMs"> = { intervalMs: 1500, timeoutMs: 30_000 };

function wait(ms: number, signal?: AbortSignal): Promise<void> {
  return new Promise((resolve) => {
    const timer = setTimeout(resolve, ms);
    signal?.addEventListener(
      "abort",
      () => {
        clearTimeout(timer);
        resolve();
      },
      { once: true }
    );
  });
}

/**
 * Reads a PENDING_PAYMENT route until the wallet's answer has made it ACTIVE or CANCELLED.
 * The first read happens one interval after the call (the POST has just answered).
 * A failed read (network blip, 5xx) is not fatal: the next interval tries again until the timeout.
 */
export async function pollRoute(routeId: string, fetchRoute: (id: string) => Promise<RouteView>, options: PollOptions): Promise<PollOutcome> {
  const { intervalMs, timeoutMs, signal, onUpdate } = options;
  const deadline = Date.now() + timeoutMs;
  while (true) {
    const remaining = deadline - Date.now();
    if (remaining <= 0) return { kind: "timeout" };
    await wait(Math.min(intervalMs, remaining), signal);
    if (signal?.aborted) return { kind: "aborted" };
    try {
      const route = await fetchRoute(routeId);
      if (signal?.aborted) return { kind: "aborted" };
      onUpdate?.(route);
      if (isSettled(route.status)) return { kind: "settled", route };
    } catch {
      // try again on the next tick
    }
  }
}
