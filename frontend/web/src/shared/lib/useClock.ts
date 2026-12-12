import { useEffect, useState } from "react";

/**
 * The wall clock, re-read every `intervalMs` while `enabled` (a countdown). Only the component that
 * calls it re-renders. This is a clock, not a poll: nothing is fetched.
 */
export function useNow(intervalMs: number, enabled = true): number {
  const [now, setNow] = useState(() => Date.now());
  useEffect(() => {
    if (!enabled) return;
    setNow(Date.now());
    const timer = setInterval(() => setNow(Date.now()), intervalMs);
    return () => clearInterval(timer);
  }, [intervalMs, enabled]);
  return now;
}

/**
 * The wall clock as of the last render, plus one re-render at `at` (ms) if that is in the future:
 * e.g. to start polling a delivery the moment it is due, without ticking every second.
 */
export function useWakeAt(at: number | null): number {
  const [, setWoken] = useState(0);
  useEffect(() => {
    if (at === null) return;
    const wait = at - Date.now();
    if (wait <= 0) return;
    const timer = setTimeout(() => setWoken((n) => n + 1), wait + 1);
    return () => clearTimeout(timer);
  }, [at]);
  return Date.now();
}
