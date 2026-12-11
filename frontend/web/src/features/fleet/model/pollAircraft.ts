import { Aircraft } from "../api/fleetApi";

export interface PollOptions {
  /** Pause between two reads. */
  intervalMs: number;
  /** Give up after this long; the aircraft may still settle later on the server. */
  timeoutMs: number;
  /** Stops polling without a result (page left…). */
  signal?: AbortSignal;
  /** Every aircraft read, settled or not, so the list shows the freshest copy. */
  onUpdate?: (aircraft: Aircraft) => void;
}

export type PollOutcome = { kind: "settled"; aircraft: Aircraft } | { kind: "timeout" } | { kind: "aborted" };

/** Same tuning as the network page (ADR 0010): every 1.5 s, give up after 30 s. */
export const DEFAULT_POLL: Pick<PollOptions, "intervalMs" | "timeoutMs"> = { intervalMs: 1500, timeoutMs: 30_000 };

/** An aircraft waits for the wallet while its order or a check is unpaid. */
export function isWaitingForPayment(aircraft: Pick<Aircraft, "status" | "pendingCheck">): boolean {
  return aircraft.status === "PENDING_PAYMENT" || aircraft.pendingCheck !== null;
}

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
 * Reads an aircraft until neither its order nor a check waits for payment. The first read happens
 * one interval after the call (the command has just answered). A failed read is not fatal: the
 * next interval tries again until the timeout.
 */
export async function pollAircraft(
  aircraftId: string,
  fetchAircraft: (id: string) => Promise<Aircraft>,
  options: PollOptions
): Promise<PollOutcome> {
  const { intervalMs, timeoutMs, signal, onUpdate } = options;
  const deadline = Date.now() + timeoutMs;
  while (true) {
    const remaining = deadline - Date.now();
    if (remaining <= 0) return { kind: "timeout" };
    await wait(Math.min(intervalMs, remaining), signal);
    if (signal?.aborted) return { kind: "aborted" };
    try {
      const aircraft = await fetchAircraft(aircraftId);
      if (signal?.aborted) return { kind: "aborted" };
      onUpdate?.(aircraft);
      if (!isWaitingForPayment(aircraft)) return { kind: "settled", aircraft };
    } catch {
      // try again on the next tick
    }
  }
}
