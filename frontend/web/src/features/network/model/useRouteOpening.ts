import { useCallback } from "react";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import { ApiError, toApiError } from "../../../shared/api/ApiError";
import { DEFAULT_POLL, PollTuning, usePollUntilSettled } from "../../../shared/query/usePollUntilSettled";
import { homeKeys } from "../../home/model/queryKeys";
import { getRoute, openRoute, OpenRouteAccepted, RouteView } from "../api/networkApi";
import { isSettled } from "./messages";
import { networkKeys } from "./queryKeys";

export type OpeningState =
  | { status: "idle" }
  | { status: "sending" }
  | { status: "pending"; accepted: OpenRouteAccepted; slow: boolean }
  | { status: "settled"; accepted: OpenRouteAccepted; route: RouteView }
  | { status: "error"; error: ApiError };

export interface UseRouteOpening {
  state: OpeningState;
  open: (from: string, to: string) => Promise<void>;
  recheck: () => void;
  /** Back to idle, e.g. when another destination is chosen. */
  reset: () => void;
}

/**
 * Opens one route from the route flow: `POST /routes` (a mutation, 202), then the route is polled
 * (`usePollUntilSettled`) until the wallet has answered. Leaving the page or calling `reset` stops
 * polling. The route list is only marked stale: the page re-reads it once the route is ACTIVE.
 */
export function useRouteOpening(poll: PollTuning = DEFAULT_POLL): UseRouteOpening {
  const queryClient = useQueryClient();
  const mutation = useMutation({
    mutationFn: ({ from, to }: { from: string; to: string }) => openRoute({ from, to }),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: networkKeys.routes.list(), refetchType: "none" });
      void queryClient.invalidateQueries({ queryKey: homeKeys.all });
    }
  });

  const accepted = mutation.data ?? null;
  const polling = usePollUntilSettled<RouteView>({
    ids: accepted ? [accepted.routeId] : [],
    queryKey: networkKeys.routes.detail,
    read: getRoute,
    isSettled: (route) => isSettled(route.status),
    poll
  });

  const { mutateAsync, reset } = mutation;
  const open = useCallback(
    async (from: string, to: string) => {
      await mutateAsync({ from, to }).catch(() => {}); // the error is in the state
    },
    [mutateAsync]
  );

  const { recheck: recheckId } = polling;
  const acceptedId = accepted?.routeId ?? null;
  const recheck = useCallback(() => {
    if (acceptedId) recheckId(acceptedId);
  }, [acceptedId, recheckId]);

  let state: OpeningState;
  if (mutation.isPending) state = { status: "sending" };
  else if (mutation.isError) state = { status: "error", error: toApiError(mutation.error, "Could not open the route.") };
  else if (accepted) {
    const route = polling.values.get(accepted.routeId) ?? null;
    state = route && isSettled(route.status) ? { status: "settled", accepted, route } : { status: "pending", accepted, slow: polling.slow.has(accepted.routeId) };
  } else state = { status: "idle" };

  return { state, open, recheck, reset };
}
