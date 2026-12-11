import { useCallback, useEffect, useRef, useState } from "react";
import { ApiError, isApiError } from "../../../shared/api/ApiError";
import { closeRoute, getRoute, listRoutes, NETWORK_ERRORS, openRoute, OpenRouteAccepted, OpenRouteRequest, RouteView } from "../api/networkApi";
import { errorMessage } from "./messages";
import { DEFAULT_POLL, pollRoute, PollOptions } from "./pollRoute";

export type ListState = { status: "loading" } | { status: "ready" } | { status: "error"; message: string };

/** What changed on the server during this visit, so Home can wait for its read model to catch up. */
export interface RouteChanges {
  /** Routes that became ACTIVE while the page was open. */
  opened: string[];
  /** Routes the player closed while the page was open. */
  closed: string[];
}

export type OpenResult = { ok: true; accepted: OpenRouteAccepted } | { ok: false; error: ApiError };

export interface UseNetwork {
  list: ListState;
  /** Newest request first. */
  routes: RouteView[];
  /** PENDING_PAYMENT routes whose polling gave up ("still processing"). */
  slow: ReadonlySet<string>;
  /** Routes with a DELETE in flight. */
  closing: ReadonlySet<string>;
  changes: RouteChanges;
  open: (request: OpenRouteRequest) => Promise<OpenResult>;
  /** Resolves to null on success, or the server's rejection. */
  close: (routeId: string) => Promise<ApiError | null>;
  /** Polls a "still processing" route again. */
  recheck: (routeId: string) => void;
  reload: () => void;
}

type PollTuning = Pick<PollOptions, "intervalMs" | "timeoutMs">;

function newestFirst(routes: RouteView[]): RouteView[] {
  return [...routes].sort((a, b) => b.requestedAt.localeCompare(a.requestedAt));
}

function toError(e: unknown, fallback: string): ApiError {
  return e instanceof ApiError ? e : new ApiError(0, "client.unexpected", fallback);
}

function addTo<T>(set: ReadonlySet<T>, value: T): ReadonlySet<T> {
  return new Set(set).add(value);
}
function removeFrom<T>(set: ReadonlySet<T>, value: T): ReadonlySet<T> {
  if (!set.has(value)) return set;
  const next = new Set(set);
  next.delete(value);
  return next;
}
const appendOnce = (list: string[], id: string) => (list.includes(id) ? list : [...list, id]);

/**
 * The Network page's one data source: the player's routes, opening (202 then polling until the
 * wallet has answered), and closing. Every PENDING_PAYMENT route in the list is polled, also ones
 * found on load, and polling stops when the page unmounts.
 */
export function useNetwork(poll: PollTuning = DEFAULT_POLL): UseNetwork {
  const [list, setList] = useState<ListState>({ status: "loading" });
  const [routes, setRoutes] = useState<RouteView[]>([]);
  const [slow, setSlow] = useState<ReadonlySet<string>>(new Set());
  const [closing, setClosing] = useState<ReadonlySet<string>>(new Set());
  const [changes, setChanges] = useState<RouteChanges>({ opened: [], closed: [] });
  const [generation, setGeneration] = useState(0);
  const watchers = useRef(new Map<string, AbortController>());
  const mounted = useRef(true);
  const { intervalMs, timeoutMs } = poll;

  const upsert = useCallback((route: RouteView) => {
    setRoutes((current) => {
      const others = current.filter((r) => r.routeId !== route.routeId);
      return newestFirst([...others, route]);
    });
  }, []);

  useEffect(() => {
    mounted.current = true;
    const active = watchers.current;
    return () => {
      mounted.current = false;
      active.forEach((controller) => controller.abort());
      active.clear();
    };
  }, []);

  useEffect(() => {
    let cancelled = false;
    setList({ status: "loading" });
    listRoutes()
      .then((loaded) => {
        if (cancelled) return;
        setRoutes(newestFirst(loaded));
        setList({ status: "ready" });
      })
      .catch((e: unknown) => {
        if (!cancelled) setList({ status: "error", message: errorMessage(toError(e, "Could not load your routes.")) });
      });
    return () => {
      cancelled = true;
    };
  }, [generation]);

  // Start one poller per pending route that is neither polled already nor given up on.
  useEffect(() => {
    for (const route of routes) {
      if (route.status !== "PENDING_PAYMENT" || watchers.current.has(route.routeId) || slow.has(route.routeId)) continue;
      const id = route.routeId;
      const controller = new AbortController();
      watchers.current.set(id, controller);
      pollRoute(id, getRoute, { intervalMs, timeoutMs, signal: controller.signal, onUpdate: upsert }).then((outcome) => {
        if (watchers.current.get(id) === controller) watchers.current.delete(id);
        if (outcome.kind === "aborted" || !mounted.current) return;
        if (outcome.kind === "timeout") setSlow((s) => addTo(s, id));
        else if (outcome.route.status === "ACTIVE") setChanges((c) => ({ ...c, opened: appendOnce(c.opened, id) }));
      });
    }
  }, [routes, slow, intervalMs, timeoutMs, upsert]);

  const open = useCallback(
    async (request: OpenRouteRequest): Promise<OpenResult> => {
      try {
        const accepted = await openRoute(request);
        if (mounted.current) {
          upsert({
            routeId: accepted.routeId,
            from: request.from,
            to: request.to,
            status: accepted.status,
            cost: accepted.cost,
            distanceKm: null,
            cancelReason: null,
            requestedAt: new Date().toISOString(),
            openedAt: null
          });
        }
        return { ok: true, accepted };
      } catch (e) {
        return { ok: false, error: toError(e, "Could not open the route.") };
      }
    },
    [upsert]
  );

  const close = useCallback(
    async (routeId: string): Promise<ApiError | null> => {
      setClosing((s) => addTo(s, routeId));
      try {
        await closeRoute(routeId);
        if (!mounted.current) return null;
        setRoutes((current) => current.map((r) => (r.routeId === routeId ? { ...r, status: "CLOSED" } : r)));
        setChanges((c) => ({ ...c, closed: appendOnce(c.closed, routeId) }));
        return null;
      } catch (e) {
        const error = toError(e, "Could not close the route.");
        if (mounted.current && (isApiError(e, NETWORK_ERRORS.routeNotActive) || isApiError(e, NETWORK_ERRORS.routeNotFound))) {
          // Our copy is stale: show what the server has now.
          getRoute(routeId)
            .then((fresh) => mounted.current && upsert(fresh))
            .catch((err: unknown) => {
              if (mounted.current && isApiError(err, NETWORK_ERRORS.routeNotFound)) {
                setRoutes((current) => current.filter((r) => r.routeId !== routeId));
              }
            });
        }
        return error;
      } finally {
        if (mounted.current) setClosing((s) => removeFrom(s, routeId));
      }
    },
    [upsert]
  );

  const recheck = useCallback((routeId: string) => setSlow((s) => removeFrom(s, routeId)), []);

  const reload = useCallback(() => {
    setSlow(new Set());
    setGeneration((g) => g + 1);
  }, []);

  return { list, routes, slow, closing, changes, open, close, recheck, reload };
}
