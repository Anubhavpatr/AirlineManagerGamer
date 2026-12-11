import { PollOptions } from "./pollRoute";

export type PollUntilOutcome<T> = { kind: "settled"; value: T } | { kind: "timeout" } | { kind: "aborted" };

export interface PollUntilOptions<T> extends Omit<PollOptions, "onUpdate"> {
  /** Every successful read, settled or not. */
  onUpdate?: (value: T) => void;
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
 * Reads something asynchronous (an audit, a hub) until `isSettled` says the wallet has answered.
 * Same rules as `pollRoute`: the first read is one interval after the call, a failed read is
 * retried on the next tick, and the poll gives up after `timeoutMs`. `read` may resolve to null
 * ("not visible yet"), which counts as not settled.
 */
export async function pollUntil<T>(
  read: () => Promise<T | null>,
  isSettled: (value: T) => boolean,
  options: PollUntilOptions<T>
): Promise<PollUntilOutcome<T>> {
  const { intervalMs, timeoutMs, signal, onUpdate } = options;
  const deadline = Date.now() + timeoutMs;
  while (true) {
    const remaining = deadline - Date.now();
    if (remaining <= 0) return { kind: "timeout" };
    await wait(Math.min(intervalMs, remaining), signal);
    if (signal?.aborted) return { kind: "aborted" };
    try {
      const value = await read();
      if (signal?.aborted) return { kind: "aborted" };
      if (value === null) continue;
      onUpdate?.(value);
      if (isSettled(value)) return { kind: "settled", value };
    } catch {
      // try again on the next tick
    }
  }
}
