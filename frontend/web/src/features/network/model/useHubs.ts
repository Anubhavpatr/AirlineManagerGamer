import { useCallback, useEffect, useRef, useState } from "react";
import { ApiError } from "../../../shared/api/ApiError";
import { buyHub, Hub, HubAccepted, listHubs } from "../api/networkApi";
import { MarketAirport } from "../api/worldApi";
import { errorMessage } from "./messages";
import { DEFAULT_POLL, PollOptions } from "./pollRoute";
import { pollUntil } from "./pollUntil";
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

type PollTuning = Pick<PollOptions, "intervalMs" | "timeoutMs">;

const oldestFirst = (hubs: Hub[]) => [...hubs].sort((a, b) => a.requestedAt.localeCompare(b.requestedAt));

/** Only ACTIVE hubs can start routes. */
export function activeHubs(list: Loadable<Hub[]>): Hub[] {
  return list.status === "ready" ? list.data.filter((h) => h.status === "ACTIVE") : [];
}

/**
 * The player's hubs: list, buy (202, then the list is polled for that hub until the wallet has
 * answered: there is no GET /hubs/{id}), and pending hubs found on load are polled the same way.
 */
export function useHubs(poll: PollTuning = DEFAULT_POLL): UseHubs {
  const [list, setList] = useState<Loadable<Hub[]>>({ status: "loading" });
  const [slow, setSlow] = useState<ReadonlySet<string>>(new Set());
  const [opened, setOpened] = useState<string[]>([]);
  const [generation, setGeneration] = useState(0);
  const watchers = useRef(new Map<string, AbortController>());
  const mounted = useRef(true);
  const { intervalMs, timeoutMs } = poll;

  const upsert = useCallback((hub: Hub) => {
    setList((current) => {
      const hubs = current.status === "ready" ? current.data : [];
      return { status: "ready", data: oldestFirst([...hubs.filter((h) => h.hubId !== hub.hubId), hub]) };
    });
  }, []);

  useEffect(() => {
    mounted.current = true;
    const active = watchers.current;
    return () => {
      mounted.current = false;
      active.forEach((c) => c.abort());
      active.clear();
    };
  }, []);

  useEffect(() => {
    let cancelled = false;
    setList({ status: "loading" });
    listHubs()
      .then((hubs) => !cancelled && setList({ status: "ready", data: oldestFirst(hubs) }))
      .catch((e: unknown) => {
        if (cancelled) return;
        setList({ status: "error", message: e instanceof ApiError ? errorMessage(e) : "Could not load your hubs." });
      });
    return () => {
      cancelled = true;
    };
  }, [generation]);

  const hubs = list.status === "ready" ? list.data : null;
  useEffect(() => {
    if (!hubs) return;
    for (const hub of hubs) {
      if (hub.status !== "PENDING_PAYMENT" || watchers.current.has(hub.hubId) || slow.has(hub.hubId)) continue;
      const id = hub.hubId;
      const controller = new AbortController();
      watchers.current.set(id, controller);
      const read = () => listHubs().then((all) => all.find((h) => h.hubId === id) ?? null);
      pollUntil(read, (h) => h.status !== "PENDING_PAYMENT", { intervalMs, timeoutMs, signal: controller.signal, onUpdate: upsert }).then((outcome) => {
        if (watchers.current.get(id) === controller) watchers.current.delete(id);
        if (outcome.kind === "aborted" || !mounted.current) return;
        if (outcome.kind === "timeout") setSlow((s) => new Set(s).add(id));
        else if (outcome.value.status === "ACTIVE") setOpened((o) => (o.includes(id) ? o : [...o, id]));
      });
    }
  }, [hubs, slow, intervalMs, timeoutMs, upsert]);

  const buy = useCallback(
    async (airport: MarketAirport): Promise<BuyHubResult> => {
      try {
        const accepted = await buyHub(airport.iata);
        if (mounted.current) {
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
          if (accepted.status === "ACTIVE") {
            setOpened((o) => [...o, accepted.hubId]);
            // Not polled (already settled): read the server's copy once for the fields we guessed.
            listHubs()
              .then((all) => {
                const fresh = all.find((h) => h.hubId === accepted.hubId);
                if (fresh && mounted.current) upsert(fresh);
              })
              .catch(() => {});
          }
        }
        return { ok: true, accepted };
      } catch (e) {
        return { ok: false, error: e instanceof ApiError ? e : new ApiError(0, "client.unexpected", "Could not buy the hub.") };
      }
    },
    [upsert]
  );

  const recheck = useCallback((hubId: string) => {
    setSlow((s) => {
      const next = new Set(s);
      next.delete(hubId);
      return next;
    });
  }, []);

  const reload = useCallback(() => {
    setSlow(new Set());
    setGeneration((g) => g + 1);
  }, []);

  return { list, slow, opened, buy, recheck, reload };
}
