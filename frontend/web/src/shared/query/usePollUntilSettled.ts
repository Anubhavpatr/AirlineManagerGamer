import { useCallback, useEffect, useRef, useState } from "react";
import { Query, QueryKey, useQueries } from "@tanstack/react-query";

/** How often to read and when to give up. */
export interface PollTuning {
  /** Pause between two reads; the first read is one interval after polling starts. */
  intervalMs: number;
  /** Give up after this long ("still processing"); the thing may still settle later on the server. */
  timeoutMs: number;
}

/** Every 1.5 s, give up after 30 s (ADR 0010), for routes, hubs, audits and aircraft alike. */
export const DEFAULT_POLL: PollTuning = { intervalMs: 1500, timeoutMs: 30_000 };

export interface PollSpec<T> {
  /** The things that wait for the server (e.g. PENDING_PAYMENT routes). Each one is polled. */
  ids: readonly string[];
  queryKey: (id: string) => QueryKey;
  /** One read. Null means "not visible yet" and counts as not settled. */
  read: (id: string) => Promise<T | null>;
  /** The stop condition: true once the wallet (or whatever is awaited) has answered. */
  isSettled: (value: T) => boolean;
  /**
   * The copy already known, so polling does not read at once. Default null. A settled seed still
   * gets one read (e.g. an audit accepted as COMPLETED, whose result only a read brings).
   */
  seed?: (id: string) => T | null;
  /** Every successful read, settled or not (e.g. to write it into a list's cache). */
  onRead?: (value: T) => void;
  poll: PollTuning;
}

export interface Polling<T> {
  /** The latest read per id, or the seed. */
  values: ReadonlyMap<string, T | null>;
  /** Ids whose polling gave up before they settled. */
  slow: ReadonlySet<string>;
  /** Polls a "still processing" id again, with a fresh timeout. */
  recheck: (id: string) => void;
  /** Restarts the timeout of every id. */
  recheckAll: () => void;
}

/**
 * The one polling rule of the app, on React Query: one query per id, read every
 * `intervalMs` through `refetchInterval`, which stops (returns false) as soon as a read made since
 * polling started is settled, or once `timeoutMs` has passed. A failed read is not fatal: the next
 * interval tries again. An id that leaves `ids` stops being polled at once, and so does everything
 * when the component unmounts.
 */
export function usePollUntilSettled<T>({ ids, queryKey, read, isSettled, seed, onRead, poll }: PollSpec<T>): Polling<T> {
  const { intervalMs, timeoutMs } = poll;
  /** When polling of each id started (or was rechecked). */
  const starts = useRef(new Map<string, number>());
  const [, rerender] = useState(0);
  const onReadRef = useRef(onRead);
  onReadRef.current = onRead;

  const now = Date.now();
  for (const id of [...starts.current.keys()]) if (!ids.includes(id)) starts.current.delete(id);
  for (const id of ids) if (!starts.current.has(id)) starts.current.set(id, now);

  const startOf = (id: string) => starts.current.get(id) ?? Date.now();
  const timedOut = (id: string) => Date.now() - startOf(id) >= timeoutMs;
  /** Settled by a read made after polling (re)started, not by an old cached answer. */
  const settledSinceStart = (id: string, data: T | null | undefined, updatedAt: number) =>
    data !== null && data !== undefined && updatedAt >= startOf(id) && isSettled(data);

  const results = useQueries({
    queries: ids.map((id) => ({
      queryKey: queryKey(id),
      queryFn: async (): Promise<T | null> => {
        const value = await read(id);
        if (value !== null) onReadRef.current?.(value);
        return value;
      },
      initialData: seed ? seed(id) : null,
      // The seed is what we knew before polling, not a read: it never stops the poll by itself.
      initialDataUpdatedAt: 0,
      staleTime: Infinity,
      retry: false,
      refetchOnMount: false,
      refetchOnReconnect: false,
      refetchIntervalInBackground: true,
      refetchInterval: (query: Query<T | null, Error, T | null, QueryKey>) =>
        settledSinceStart(id, query.state.data, query.state.dataUpdatedAt) || timedOut(id) ? false : intervalMs
    }))
  });

  const values = new Map<string, T | null>();
  const slow = new Set<string>();
  ids.forEach((id, i) => {
    const result = results[i]!;
    values.set(id, result.data ?? null);
    if (!result.isFetching && timedOut(id) && !settledSinceStart(id, result.data, result.dataUpdatedAt)) slow.add(id);
  });

  // Re-render once at the next deadline. Without it, a read that ends just before the deadline
  // renders "not slow yet", the options effect then stops the interval just after it, and nothing
  // renders again: "still processing" would never show. A one-shot timer, not a poll: nothing is read.
  useEffect(() => {
    const at = Date.now();
    let next = Infinity;
    for (const id of ids) {
      const deadline = (starts.current.get(id) ?? at) + timeoutMs;
      if (deadline > at && deadline < next) next = deadline;
    }
    if (next === Infinity) return;
    const timer = setTimeout(() => rerender((n) => n + 1), next - at + 1);
    return () => clearTimeout(timer);
  });

  const recheck = useCallback((id: string) => {
    starts.current.set(id, Date.now());
    rerender((n) => n + 1);
  }, []);
  const recheckAll = useCallback(() => {
    const at = Date.now();
    for (const id of starts.current.keys()) starts.current.set(id, at);
    rerender((n) => n + 1);
  }, []);

  return { values, slow, recheck, recheckAll };
}
