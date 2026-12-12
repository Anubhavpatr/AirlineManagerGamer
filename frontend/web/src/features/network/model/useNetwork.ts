import { useCallback, useMemo, useState } from "react";
import { useMutation, useMutationState, useQuery, useQueryClient } from "@tanstack/react-query";
import { ApiError, isApiError, toApiError } from "../../../shared/api/ApiError";
import { DEFAULT_POLL, PollTuning, usePollUntilSettled } from "../../../shared/query/usePollUntilSettled";
import { homeKeys } from "../../home/model/queryKeys";
import { closeRoute, getRoute, listRoutes, NETWORK_ERRORS, openRoute, OpenRouteAccepted, OpenRouteRequest, RouteView } from "../api/networkApi";
import { errorMessage, isSettled } from "./messages";
import { networkKeys, networkMutations } from "./queryKeys";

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

function newestFirst(routes: readonly RouteView[]): RouteView[] {
  return [...routes].sort((a, b) => b.requestedAt.localeCompare(a.requestedAt));
}

const appendOnce = (list: string[], id: string) => (list.includes(id) ? list : [...list, id]);

/** The cached route list with `route` put in (or replaced); untouched while the list is not loaded. */
export function upsertRoute(list: RouteView[] | undefined, route: RouteView): RouteView[] | undefined {
  return list ? [...list.filter((r) => r.routeId !== route.routeId), route] : list;
}

/**
 * The Network page's one data source: the player's routes (`useQuery`), opening (202, then the
 * route is polled until the wallet has answered) and closing (`useMutation`). Every
 * PENDING_PAYMENT route in the list is polled through `usePollUntilSettled` (`refetchInterval`,
 * stops when ACTIVE / CANCELLED or after the timeout), also ones found on load; each read is
 * written into the list's cache. Polling stops when the page unmounts.
 */
export function useNetwork(poll: PollTuning = DEFAULT_POLL): UseNetwork {
  const queryClient = useQueryClient();
  const [changes, setChanges] = useState<RouteChanges>({ opened: [], closed: [] });
  const listQuery = useQuery({ queryKey: networkKeys.routes.list(), queryFn: listRoutes });
  const routes = useMemo(() => newestFirst(listQuery.data ?? []), [listQuery.data]);

  const upsert = useCallback(
    (route: RouteView) => queryClient.setQueryData<RouteView[]>(networkKeys.routes.list(), (list) => upsertRoute(list, route)),
    [queryClient]
  );
  const markListStale = useCallback(() => {
    // The cache already holds the server's answer; the next mount re-reads, nothing re-reads now.
    void queryClient.invalidateQueries({ queryKey: networkKeys.routes.list(), refetchType: "none" });
    void queryClient.invalidateQueries({ queryKey: homeKeys.all });
  }, [queryClient]);

  const pendingIds = routes.filter((r) => r.status === "PENDING_PAYMENT").map((r) => r.routeId);
  const polling = usePollUntilSettled<RouteView>({
    ids: pendingIds,
    queryKey: networkKeys.routes.detail,
    read: getRoute,
    isSettled: (route) => isSettled(route.status),
    seed: (id) => routes.find((r) => r.routeId === id) ?? null,
    onRead: (route) => {
      upsert(route);
      if (route.status === "ACTIVE") {
        setChanges((c) => ({ ...c, opened: appendOnce(c.opened, route.routeId) }));
        markListStale();
      }
    },
    poll
  });

  const openMutation = useMutation({
    mutationFn: (request: OpenRouteRequest) => openRoute(request),
    onSuccess: (accepted, request) => {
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
      markListStale();
    }
  });
  const { mutateAsync: openAsync } = openMutation;

  const closeMutation = useMutation({
    mutationKey: networkMutations.closeRoute,
    mutationFn: (routeId: string) => closeRoute(routeId),
    onSuccess: (_void, routeId) => {
      queryClient.setQueryData<RouteView[]>(networkKeys.routes.list(), (list) =>
        list?.map((r) => (r.routeId === routeId ? { ...r, status: "CLOSED" as const } : r))
      );
      setChanges((c) => ({ ...c, closed: appendOnce(c.closed, routeId) }));
      markListStale();
      void queryClient.invalidateQueries({ queryKey: networkKeys.hubs.list(), refetchType: "none" }); // route counts
    },
    onError: (error, routeId) => {
      if (!isApiError(error, NETWORK_ERRORS.routeNotActive) && !isApiError(error, NETWORK_ERRORS.routeNotFound)) return;
      // Our copy is stale: show what the server has now.
      queryClient
        .fetchQuery({ queryKey: networkKeys.routes.detail(routeId), queryFn: () => getRoute(routeId), staleTime: 0, retry: false })
        .then(upsert)
        .catch((err: unknown) => {
          if (isApiError(err, NETWORK_ERRORS.routeNotFound)) {
            queryClient.setQueryData<RouteView[]>(networkKeys.routes.list(), (list) => list?.filter((r) => r.routeId !== routeId));
          }
        });
    }
  });
  const { mutateAsync: closeAsync } = closeMutation;

  const closingIds = useMutationState({
    filters: { mutationKey: networkMutations.closeRoute, status: "pending" },
    select: (mutation) => mutation.state.variables as string
  });
  const closing = useMemo(() => new Set(closingIds), [closingIds]);

  const open = useCallback(
    async (request: OpenRouteRequest): Promise<OpenResult> => {
      try {
        return { ok: true, accepted: await openAsync(request) };
      } catch (e) {
        return { ok: false, error: toApiError(e, "Could not open the route.") };
      }
    },
    [openAsync]
  );

  const close = useCallback(
    async (routeId: string): Promise<ApiError | null> => {
      try {
        await closeAsync(routeId);
        return null;
      } catch (e) {
        return toApiError(e, "Could not close the route.");
      }
    },
    [closeAsync]
  );

  const { recheckAll } = polling;
  const { refetch } = listQuery;
  const reload = useCallback(() => {
    recheckAll();
    void refetch();
  }, [recheckAll, refetch]);

  let list: ListState;
  if (listQuery.data) list = { status: "ready" };
  else if (listQuery.isPending || listQuery.isFetching) list = { status: "loading" };
  else list = { status: "error", message: errorMessage(toApiError(listQuery.error, "Could not load your routes.")) };

  return { list, routes, slow: polling.slow, closing, changes, open, close, recheck: polling.recheck, reload };
}
