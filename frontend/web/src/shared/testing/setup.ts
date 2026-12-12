import { notifyManager } from "@tanstack/react-query";

/**
 * Vitest setup (vite.config.ts `test.setupFiles`). React Query batches its notifications through
 * setTimeout(0); with fake timers that lands one tick after the read that caused it. A microtask
 * scheduler delivers it with the read, so `advanceTimersByTimeAsync(n)` shows the state at n.
 */
notifyManager.setScheduler(queueMicrotask);
