import { useEffect, useState } from "react";

/**
 * `value` once it has not changed for `delayMs` (e.g. a quote asked only when the player stops
 * typing). A timer, not a fetch: the caller keys a `useQuery` on the result.
 */
export function useDebouncedValue<T>(value: T, delayMs: number): T {
  const [debounced, setDebounced] = useState(value);
  useEffect(() => {
    const timer = setTimeout(() => setDebounced(value), delayMs);
    return () => clearTimeout(timer);
  }, [value, delayMs]);
  return debounced;
}
