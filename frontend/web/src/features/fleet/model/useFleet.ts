import { useCallback, useEffect, useRef, useState } from "react";
import { ApiError, isApiError } from "../../../shared/api/ApiError";
import {
  Aircraft,
  AircraftModel,
  AssignRequest,
  assignAircraft,
  buyAircraft,
  BuyAircraftAccepted,
  BuyAircraftRequest,
  CabinLayout,
  CheckAccepted,
  CheckType,
  FLEET_ERRORS,
  getAircraft,
  listAircraft,
  reconfigureCabin,
  requestCheck,
  unassignAircraft
} from "../api/fleetApi";
import { errorMessage } from "./messages";
import { DEFAULT_POLL, isWaitingForPayment, pollAircraft, PollOptions } from "./pollAircraft";

export type FleetListState = { status: "loading" } | { status: "ready" } | { status: "error"; message: string };

export type BuyResult = { ok: true; accepted: BuyAircraftAccepted } | { ok: false; error: ApiError };
export type CheckResult = { ok: true; accepted: CheckAccepted } | { ok: false; error: ApiError };

export interface UseFleet {
  list: FleetListState;
  /** Newest order first. */
  aircraft: Aircraft[];
  /** Aircraft whose payment polling gave up ("still processing"). */
  slow: ReadonlySet<string>;
  /** Aircraft with a command in flight. */
  busy: ReadonlySet<string>;
  buy: (request: BuyAircraftRequest, model: Pick<AircraftModel, "name">) => Promise<BuyResult>;
  /** Each command resolves to null on success, or the server's rejection. */
  reconfigure: (aircraftId: string, cabin: CabinLayout) => Promise<ApiError | null>;
  assign: (aircraftId: string, assignment: AssignRequest) => Promise<ApiError | null>;
  unassign: (aircraftId: string) => Promise<ApiError | null>;
  check: (aircraftId: string, type: CheckType) => Promise<CheckResult>;
  /** Polls a "still processing" aircraft again. */
  recheck: (aircraftId: string) => void;
  reload: () => void;
}

type PollTuning = Pick<PollOptions, "intervalMs" | "timeoutMs">;

function newestFirst(list: Aircraft[]): Aircraft[] {
  return [...list].sort((a, b) => b.orderedAt.localeCompare(a.orderedAt));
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

/**
 * The Fleet page's one data source: the player's aircraft and every command on them. Buying and
 * checks answer 202 and are paid through the wallet saga, so every aircraft that waits for a
 * payment (PENDING_PAYMENT or a pendingCheck) is polled, also ones found on load. Polling stops
 * when the page unmounts.
 */
export function useFleet(poll: PollTuning = DEFAULT_POLL): UseFleet {
  const [list, setList] = useState<FleetListState>({ status: "loading" });
  const [aircraft, setAircraft] = useState<Aircraft[]>([]);
  const [slow, setSlow] = useState<ReadonlySet<string>>(new Set());
  const [busy, setBusy] = useState<ReadonlySet<string>>(new Set());
  const [generation, setGeneration] = useState(0);
  const watchers = useRef(new Map<string, AbortController>());
  const mounted = useRef(true);
  const { intervalMs, timeoutMs } = poll;

  const upsert = useCallback((one: Aircraft) => {
    setAircraft((current) => newestFirst([...current.filter((a) => a.aircraftId !== one.aircraftId), one]));
  }, []);
  const patch = useCallback((id: string, change: Partial<Aircraft>) => {
    setAircraft((current) => current.map((a) => (a.aircraftId === id ? { ...a, ...change } : a)));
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
    listAircraft()
      .then((loaded) => {
        if (cancelled) return;
        setAircraft(newestFirst(loaded));
        setList({ status: "ready" });
      })
      .catch((e: unknown) => {
        if (!cancelled) setList({ status: "error", message: errorMessage(toError(e, "Could not load your fleet.")) });
      });
    return () => {
      cancelled = true;
    };
  }, [generation]);

  // One poller per aircraft waiting for a payment that is neither polled already nor given up on.
  useEffect(() => {
    for (const one of aircraft) {
      const id = one.aircraftId;
      if (!isWaitingForPayment(one) || watchers.current.has(id) || slow.has(id)) continue;
      const controller = new AbortController();
      watchers.current.set(id, controller);
      pollAircraft(id, getAircraft, { intervalMs, timeoutMs, signal: controller.signal, onUpdate: upsert }).then((outcome) => {
        if (watchers.current.get(id) === controller) watchers.current.delete(id);
        if (outcome.kind === "timeout" && mounted.current) setSlow((s) => addTo(s, id));
      });
    }
  }, [aircraft, slow, intervalMs, timeoutMs, upsert]);

  /** After a rejection our copy may be stale: show what the server has now. */
  const refresh = useCallback(
    (id: string, error: unknown) => {
      if (!mounted.current || !(error instanceof ApiError)) return;
      if (error.code === FLEET_ERRORS.aircraftNotFound) {
        setAircraft((current) => current.filter((a) => a.aircraftId !== id));
        return;
      }
      if (error.status !== 409) return;
      getAircraft(id)
        .then((fresh) => mounted.current && upsert(fresh))
        .catch((err: unknown) => {
          if (mounted.current && isApiError(err, FLEET_ERRORS.aircraftNotFound)) {
            setAircraft((current) => current.filter((a) => a.aircraftId !== id));
          }
        });
    },
    [upsert]
  );

  /** Runs one command on an aircraft with the busy flag set. */
  const run = useCallback(
    async <T,>(id: string, fallback: string, command: () => Promise<T>, onDone: (result: T) => void): Promise<{ ok: true; result: T } | { ok: false; error: ApiError }> => {
      setBusy((s) => addTo(s, id));
      try {
        const result = await command();
        if (mounted.current) onDone(result);
        return { ok: true, result };
      } catch (e) {
        refresh(id, e);
        return { ok: false, error: toError(e, fallback) };
      } finally {
        if (mounted.current) setBusy((s) => removeFrom(s, id));
      }
    },
    [refresh]
  );

  const buy = useCallback(
    async (request: BuyAircraftRequest, model: Pick<AircraftModel, "name">): Promise<BuyResult> => {
      try {
        const accepted = await buyAircraft(request);
        if (mounted.current) {
          upsert({
            aircraftId: accepted.aircraftId,
            modelId: request.modelId,
            modelName: model.name,
            registration: "",
            status: accepted.status,
            economy: request.economy,
            business: request.business,
            first: request.first,
            wearPercent: 0,
            ageBand: 1,
            assignment: null,
            pendingCheck: null,
            price: accepted.price,
            orderedAt: new Date().toISOString(),
            deliveredAt: null,
            cancelReason: null
          });
        }
        return { ok: true, accepted };
      } catch (e) {
        return { ok: false, error: toError(e, "Could not place the order.") };
      }
    },
    [upsert]
  );

  const reconfigure = useCallback(
    async (id: string, cabin: CabinLayout) => {
      const outcome = await run(id, "Could not change the cabin.", () => reconfigureCabin(id, cabin), upsert);
      return outcome.ok ? null : outcome.error;
    },
    [run, upsert]
  );

  const assign = useCallback(
    async (id: string, assignment: AssignRequest) => {
      const outcome = await run(id, "Could not assign the aircraft.", () => assignAircraft(id, assignment), upsert);
      return outcome.ok ? null : outcome.error;
    },
    [run, upsert]
  );

  const unassign = useCallback(
    async (id: string) => {
      const outcome = await run(id, "Could not unassign the aircraft.", () => unassignAircraft(id), () => patch(id, { assignment: null }));
      return outcome.ok ? null : outcome.error;
    },
    [run, patch]
  );

  const check = useCallback(
    async (id: string, type: CheckType): Promise<CheckResult> => {
      // The 202 means the check waits for payment: mark it so the poller picks the aircraft up.
      const outcome = await run(id, "Could not request the check.", () => requestCheck(id, type), (accepted) => patch(id, { pendingCheck: accepted.check }));
      return outcome.ok ? { ok: true, accepted: outcome.result } : outcome;
    },
    [run, patch]
  );

  const recheck = useCallback((id: string) => setSlow((s) => removeFrom(s, id)), []);

  const reload = useCallback(() => {
    setSlow(new Set());
    setGeneration((g) => g + 1);
  }, []);

  return { list, aircraft, slow, busy, buy, reconfigure, assign, unassign, check, recheck, reload };
}
