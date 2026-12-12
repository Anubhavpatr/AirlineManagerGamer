import { useCallback, useMemo } from "react";
import { useMutation, useMutationState, useQuery, useQueryClient } from "@tanstack/react-query";
import { ApiError, isApiError, toApiError } from "../../../shared/api/ApiError";
import { DEFAULT_POLL, PollTuning, usePollUntilSettled } from "../../../shared/query/usePollUntilSettled";
import { homeKeys } from "../../home/model/queryKeys";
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
import { fleetKeys, fleetMutations } from "./queryKeys";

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

/** An aircraft waits for the wallet while its order or a check is unpaid: the polling rule. */
export function isWaitingForPayment(aircraft: Pick<Aircraft, "status" | "pendingCheck">): boolean {
  return aircraft.status === "PENDING_PAYMENT" || aircraft.pendingCheck !== null;
}

function newestFirst(list: readonly Aircraft[]): Aircraft[] {
  return [...list].sort((a, b) => b.orderedAt.localeCompare(a.orderedAt));
}

/** Variables of every command on one aircraft (the mutation key is shared, for `busy`). */
interface Command {
  aircraftId: string;
}

/**
 * The Fleet page's one data source: the player's aircraft (`useQuery`) and every command on them
 * (`useMutation`). Buying and checks answer 202 and are paid through the wallet saga, so every
 * aircraft that waits for a payment (PENDING_PAYMENT or a pendingCheck) is polled with
 * `usePollUntilSettled`, also ones found on load; each read is written into the list. Polling
 * stops when the page unmounts.
 */
export function useFleet(poll: PollTuning = DEFAULT_POLL): UseFleet {
  const queryClient = useQueryClient();
  const listKey = fleetKeys.aircraft.list();
  const listQuery = useQuery({ queryKey: listKey, queryFn: listAircraft });
  const aircraft = useMemo(() => newestFirst(listQuery.data ?? []), [listQuery.data]);

  const update = useCallback(
    (change: (list: Aircraft[]) => Aircraft[]) => queryClient.setQueryData<Aircraft[]>(fleetKeys.aircraft.list(), (list) => (list ? change(list) : list)),
    [queryClient]
  );
  const upsert = useCallback((one: Aircraft) => update((list) => [...list.filter((a) => a.aircraftId !== one.aircraftId), one]), [update]);
  const patch = useCallback(
    (id: string, change: Partial<Aircraft>) => update((list) => list.map((a) => (a.aircraftId === id ? { ...a, ...change } : a))),
    [update]
  );
  const remove = useCallback((id: string) => update((list) => list.filter((a) => a.aircraftId !== id)), [update]);

  /** After a write: the cache holds the server's answer; Home shows fleet counts and the wallet. */
  const afterWrite = useCallback(() => {
    void queryClient.invalidateQueries({ queryKey: fleetKeys.aircraft.list(), refetchType: "none" });
    void queryClient.invalidateQueries({ queryKey: homeKeys.all });
  }, [queryClient]);

  const polling = usePollUntilSettled<Aircraft>({
    ids: aircraft.filter(isWaitingForPayment).map((a) => a.aircraftId),
    queryKey: fleetKeys.aircraft.detail,
    read: getAircraft,
    isSettled: (a) => !isWaitingForPayment(a),
    seed: (id) => aircraft.find((a) => a.aircraftId === id) ?? null,
    onRead: (one) => {
      upsert(one);
      if (!isWaitingForPayment(one)) afterWrite();
    },
    poll
  });

  /** After a rejection our copy may be stale: show what the server has now. */
  const refresh = useCallback(
    (error: unknown, { aircraftId: id }: Command) => {
      if (!(error instanceof ApiError)) return;
      if (error.code === FLEET_ERRORS.aircraftNotFound) return remove(id);
      if (error.status !== 409) return;
      queryClient
        .fetchQuery({ queryKey: fleetKeys.aircraft.detail(id), queryFn: () => getAircraft(id), staleTime: 0, retry: false })
        .then(upsert)
        .catch((err: unknown) => {
          if (isApiError(err, FLEET_ERRORS.aircraftNotFound)) remove(id);
        });
    },
    [queryClient, remove, upsert]
  );

  const buyMutation = useMutation({
    mutationFn: ({ request }: { request: BuyAircraftRequest; model: Pick<AircraftModel, "name"> }) => buyAircraft(request),
    onSuccess: (accepted, { request, model }) => {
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
      afterWrite();
    }
  });

  const command = { mutationKey: fleetMutations.aircraftCommand, onError: refresh };
  const reconfigureMutation = useMutation({
    ...command,
    mutationFn: ({ aircraftId, cabin }: Command & { cabin: CabinLayout }) => reconfigureCabin(aircraftId, cabin),
    onSuccess: (one: Aircraft) => {
      upsert(one);
      afterWrite();
    }
  });
  const assignMutation = useMutation({
    ...command,
    mutationFn: ({ aircraftId, assignment }: Command & { assignment: AssignRequest }) => assignAircraft(aircraftId, assignment),
    onSuccess: (one: Aircraft) => {
      upsert(one);
      afterWrite();
    }
  });
  const unassignMutation = useMutation({
    ...command,
    mutationFn: ({ aircraftId }: Command) => unassignAircraft(aircraftId),
    onSuccess: (_void: void, { aircraftId }: Command) => {
      patch(aircraftId, { assignment: null });
      afterWrite();
    }
  });
  const checkMutation = useMutation({
    ...command,
    mutationFn: ({ aircraftId, type }: Command & { type: CheckType }) => requestCheck(aircraftId, type),
    // The 202 means the check waits for payment: mark it, so polling picks the aircraft up.
    onSuccess: (accepted: CheckAccepted, { aircraftId }: Command & { type: CheckType }) => {
      patch(aircraftId, { pendingCheck: accepted.check });
      afterWrite();
    }
  });

  const busyIds = useMutationState({
    filters: { mutationKey: fleetMutations.aircraftCommand, status: "pending" },
    select: (mutation) => (mutation.state.variables as Command).aircraftId
  });
  const busy = useMemo(() => new Set(busyIds), [busyIds]);

  const { mutateAsync: buyAsync } = buyMutation;
  const buy = useCallback(
    async (request: BuyAircraftRequest, model: Pick<AircraftModel, "name">): Promise<BuyResult> => {
      try {
        return { ok: true, accepted: await buyAsync({ request, model }) };
      } catch (e) {
        return { ok: false, error: toApiError(e, "Could not place the order.") };
      }
    },
    [buyAsync]
  );

  /** Runs a command; null on success, the rejection otherwise. */
  const run = useCallback(async (send: () => Promise<unknown>, fallback: string): Promise<ApiError | null> => {
    try {
      await send();
      return null;
    } catch (e) {
      return toApiError(e, fallback);
    }
  }, []);

  const { mutateAsync: reconfigureAsync } = reconfigureMutation;
  const { mutateAsync: assignAsync } = assignMutation;
  const { mutateAsync: unassignAsync } = unassignMutation;
  const { mutateAsync: checkAsync } = checkMutation;

  const reconfigure = useCallback(
    (aircraftId: string, cabin: CabinLayout) => run(() => reconfigureAsync({ aircraftId, cabin }), "Could not change the cabin."),
    [run, reconfigureAsync]
  );
  const assign = useCallback(
    (aircraftId: string, assignment: AssignRequest) => run(() => assignAsync({ aircraftId, assignment }), "Could not assign the aircraft."),
    [run, assignAsync]
  );
  const unassign = useCallback((aircraftId: string) => run(() => unassignAsync({ aircraftId }), "Could not unassign the aircraft."), [run, unassignAsync]);
  const check = useCallback(
    async (aircraftId: string, type: CheckType): Promise<CheckResult> => {
      try {
        return { ok: true, accepted: await checkAsync({ aircraftId, type }) };
      } catch (e) {
        return { ok: false, error: toApiError(e, "Could not request the check.") };
      }
    },
    [checkAsync]
  );

  const { recheckAll } = polling;
  const { refetch } = listQuery;
  const reload = useCallback(() => {
    recheckAll();
    void refetch();
  }, [recheckAll, refetch]);

  let list: FleetListState;
  if (listQuery.data) list = { status: "ready" };
  else if (listQuery.isPending || listQuery.isFetching) list = { status: "loading" };
  else list = { status: "error", message: errorMessage(toApiError(listQuery.error, "Could not load your fleet.")) };

  return { list, aircraft, slow: polling.slow, busy, buy, reconfigure, assign, unassign, check, recheck: polling.recheck, reload };
}
