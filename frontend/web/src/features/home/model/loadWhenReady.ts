import { isApiError } from "../../../shared/api/ApiError";
import { HomeDashboardV1, NOT_READY } from "../api/homeApi";

export interface RetryOptions {
  attempts: number;
  delayMs: number;
  sleep?: (ms: number) => Promise<void>;
  /** When a complete dashboard counts as up to date. Default: any complete dashboard. */
  isFresh?: (dashboard: HomeDashboardV1) => boolean;
}

const defaultSleep = (ms: number) => new Promise<void>((resolve) => setTimeout(resolve, ms));

export function isComplete(dashboard: HomeDashboardV1): boolean {
  return dashboard.player !== null && dashboard.wallet !== null;
}

/**
 * Right after registration the dashboard is built asynchronously from events: first 404
 * home.not_ready, then partial (player or wallet still null). Retries until complete or out of
 * attempts. Returns the last partial dashboard if one arrived; otherwise rethrows the last error.
 * Any error other than not-ready is thrown at once. With `isFresh`, a complete dashboard that does not
 * yet reflect a change the player just made (e.g. a route opened) is treated like a partial one.
 */
export async function loadWhenReady(
  fetchDashboard: () => Promise<HomeDashboardV1>,
  { attempts, delayMs, sleep = defaultSleep, isFresh = () => true }: RetryOptions
): Promise<HomeDashboardV1> {
  let lastPartial: HomeDashboardV1 | null = null;
  let lastError: unknown = null;
  for (let attempt = 1; attempt <= attempts; attempt++) {
    try {
      const dashboard = await fetchDashboard();
      if (isComplete(dashboard) && isFresh(dashboard)) return dashboard;
      lastPartial = dashboard;
    } catch (e) {
      if (!isApiError(e, NOT_READY)) throw e;
      lastError = e;
    }
    if (attempt < attempts) await sleep(delayMs);
  }
  if (lastPartial) return lastPartial;
  throw lastError;
}
