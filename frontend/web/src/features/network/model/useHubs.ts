import { useCallback, useMemo, useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { ApiError, toApiError } from "../../../shared/api/ApiError";
import { DEFAULT_POLL, PollTuning, usePollUntilSettled } from "../../../shared/query/usePollUntilSettled";
import { homeKeys } from "../../home/model/queryKeys";
import { buyHub, Hub, HubAccepted, listHubs } from "../api/networkApi";
import { MarketAirport } from "../api/worldApi";
import { errorMessage } from "./messages";
import { networkKeys } from "./queryKeys";
import { Loadable } from "./useAirportBrowser";

export type BuyHubResult = { ok: true; accepted: HubAccepted } | { ok: false; error: ApiError };

export interface UseHubs {
  list: Loadable<Hub[]>;
  /** PENDING_PAYMENT hubs whose polling gave up ("still processing"). */
  slow: ReadonlySet<string>;
  /** Hubs bought during this visit that became ACTIVE. */
  opened: readonly string[];
  buy: (airport: MarketAirport) => Promise<BuyHubResult>;
  recheck: (hubId: string) => void;
  reload: () => void;
}

const oldestFirst = (hubs: readonly Hub[]) => [...hubs].sort((a, b) => a.requestedAt.localeCompare(b.requestedAt));
const isPending = (hub: Hub) => hub.status === "PENDING_PAYMENT";

/** Only ACTIVE hubs can start routes. */
export function activeHubs(list: Loadable<Hub[]>): Hub[] {
  return list.status === "ready" ? list.data.filter((h) => h.status === "ACTIVE") : [];
}

/** One pending hub as the list shows it; null while the list does not show it yet. */
export function readHub(hubId: string): Promise<Hub | null> {
  return listHubs().then((all) => all.find((h) => h.hubId === hubId) ?? null);
}

/**
 * The player's hubs: the list (`useQuery`), buying one (`useMutation`, 202), and every
 * PENDING_PAYMENT hub polled until the wallet has answered (`usePollUntilSettled`; there is no
 * GET /hubs/{id}, so a read is the list, filtered), also ones found on load.
 */
export function useHubs(poll: PollTuning = DEFAULT_POLL): UseHubs {
  const queryClient = useQueryClient();
  const [opened, setOpened] = useState<string[]>([]);
  const listQuery = useQuery({ queryKey: networkKeys.hubs.list(), queryFn: listHubs });
  const hubs = useMemo(() => (listQuery.data ? oldestFirst(listQuery.data) : null), [listQuery.data]);

  const upsert = useCallback(
    (hub: Hub) => queryClient.setQueryData<Hub[]>(networkKeys.hubs.list(), (list) => [...(list ?? []).filter((h) => h.hubId !== hub.hubId), hub]),
    [queryClient]
  );
  const markOpened = useCallback((hubId: string) => setOpened((o) => (o.includes(hubId) ? o : [...o, hubId])), []);

  const polling = usePollUntilSettled<Hub>({
    ids: (hubs ?? []).filter(isPending).map((h) => h.hubId),
    queryKey: networkKeys.hubs.detail,
    read: readHub,
    isSettled: (hub) => !isPending(hub),
    seed: (id) => hubs?.find((h) => h.hubId === id) ?? null,
    onRead: (hub) => {
      upsert(hub);
      if (hub.status === "ACTIVE") {
        markOpened(hub.hubId);
        void queryClient.invalidateQueries({ queryKey: homeKeys.all });
      }
    },
    poll
  });

  const mutation = useMutation({
    mutationFn: (airport: MarketAirport) => buyHub(airport.iata),
    onSuccess: (accepted, airport) => {
      const now = new Date().toISOString();
      upsert({
        hubId: accepted.hubId,
        iata: airport.iata,
        name: airport.name,
        city: airport.city,
        countryCode: airport.countryCode,
        status: accepted.status,
        price: accepted.price,
        free: accepted.price === 0,
        runwayCategory: airport.runwayCategory,
        annualPassengers: airport.annualPassengers,
        taxPerFlight: airport.taxPerFlight,
        routeCount: 0,
        totalRouteKm: 0,
        cancelReason: null,
        requestedAt: now,
        activeAt: accepted.status === "ACTIVE" ? now : null
      });
      void queryClient.invalidateQueries({ queryKey: homeKeys.all });
      if (accepted.status === "ACTIVE") {
        markOpened(accepted.hubId);
        // Settled at once (the free first hub), so not polled: the server's copy replaces the guess.
        void queryClient.invalidateQueries({ queryKey: networkKeys.hubs.list() });
      } else {
        // Polled from here; the next mount re-reads the list.
        void queryClient.invalidateQueries({ queryKey: networkKeys.hubs.list(), refetchType: "none" });
      }
    }
  });
  const { mutateAsync } = mutation;

  const buy = useCallback(
    async (airport: MarketAirport): Promise<BuyHubResult> => {
      try {
        return { ok: true, accepted: await mutateAsync(airport) };
      } catch (e) {
        return { ok: false, error: toApiError(e, "Could not buy the hub.") };
      }
    },
    [mutateAsync]
  );

  const { recheckAll } = polling;
  const { refetch } = listQuery;
  const reload = useCallback(() => {
    recheckAll();
    void refetch();
  }, [recheckAll, refetch]);

  let list: Loadable<Hub[]>;
  if (hubs) list = { status: "ready", data: hubs };
  else if (listQuery.isPending || listQuery.isFetching) list = { status: "loading" };
  else list = { status: "error", message: listQuery.error instanceof ApiError ? errorMessage(listQuery.error) : "Could not load your hubs." };

  return { list, slow: polling.slow, opened, buy, recheck: polling.recheck, reload };
}
