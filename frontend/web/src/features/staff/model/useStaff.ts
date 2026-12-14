import { useCallback, useEffect, useRef, useState } from "react";
import { useMutation, useMutationState, useQuery, useQueryClient } from "@tanstack/react-query";
import { ApiError, toApiError } from "../../../shared/api/ApiError";
import { DEFAULT_POLL, PollTuning, usePollUntilSettled } from "../../../shared/query/usePollUntilSettled";
import { homeKeys } from "../../home/model/queryKeys";
import { invalidateWallet } from "../../wallet/model/queryKeys";
import { getHiring, getStaff, Hiring, hireStaff, PendingHiring, retireStaff, Staff, STAFF_ERRORS } from "../api/staffApi";
import { isHiringSettled } from "./workforce";
import { staffKeys, staffMutations } from "./queryKeys";

export type StaffState = { status: "loading" } | { status: "error"; error: ApiError; reload: () => void } | { status: "ready"; staff: Staff };

/** The followed hiring: seeded from the 202 (or the read model's `pendingHiring`), then each read. */
export interface FollowedHiring {
  hiring: Hiring;
  /** The poll gave up while the payment was still pending ("still processing"). */
  slow: boolean;
}

export interface UseStaff {
  state: StaffState;
  hiring: FollowedHiring | null;
  /** A hire request is in flight, or a hiring waits for the wallet. */
  hiringBusy: boolean;
  retiring: boolean;
  hire: (workers: number) => Promise<ApiError | null>;
  retire: (workers: number) => Promise<ApiError | null>;
  recheck: () => void;
}

const fromPending = (p: PendingHiring): Hiring => ({ ...p, status: "PAYMENT_PENDING" });

/** Codes after which the numbers on screen are stale: the read model is re-read. */
const STALE_CODES: ReadonlySet<string> = new Set([STAFF_ERRORS.notEnoughAgencyWorkers, STAFF_ERRORS.hiringPending, STAFF_ERRORS.notEnoughIdleWorkers]);

/**
 * The workforce (brief Part 2 A): the read model, hiring and retirement. A hiring answers 202
 * PAYMENT_PENDING and is polled with `usePollUntilSettled` on `GET /hiring/{id}` until HIRED,
 * REJECTED or TIMED_OUT; a hiring found in `pendingHiring` (after a reload) is followed the same
 * way. Once it settles, the read model, Home and the wallet are invalidated. A retirement answers
 * 200 with the read model, written to the cache; Home is invalidated.
 */
export function useStaff(poll: PollTuning = DEFAULT_POLL): UseStaff {
  const queryClient = useQueryClient();
  const query = useQuery({ queryKey: staffKeys.overview(), queryFn: () => getStaff() });
  const [followed, setFollowed] = useState<string | null>(null);
  const seeds = useRef(new Map<string, Hiring>());

  const pending = query.data?.pendingHiring ?? null;
  if (pending && !seeds.current.has(pending.requestId)) seeds.current.set(pending.requestId, fromPending(pending));

  const polling = usePollUntilSettled<Hiring>({
    ids: followed ? [followed] : [],
    queryKey: staffKeys.hiring.poll,
    read: getHiring,
    isSettled: (h) => isHiringSettled(h.status),
    seed: (id) => seeds.current.get(id) ?? null,
    onRead: (h) => {
      if (!isHiringSettled(h.status)) return;
      void queryClient.invalidateQueries({ queryKey: staffKeys.overview() });
      // HIRED: cash left. REJECTED / TIMED_OUT: nothing, or a late debit that is refunded.
      invalidateWallet(queryClient);
    },
    poll
  });

  const current = followed ? (polling.values.get(followed) ?? seeds.current.get(followed) ?? null) : null;
  const currentSettled = current !== null && isHiringSettled(current.status);

  // A hiring pending on the server (reload, another tab) is followed unless one is already followed and still pending.
  const pendingId = pending?.requestId ?? null;
  useEffect(() => {
    if (pendingId && pendingId !== followed && (followed === null || currentSettled)) setFollowed(pendingId);
  }, [pendingId, followed, currentSettled]);

  const onStaleError = (error: unknown) => {
    if (error instanceof ApiError && STALE_CODES.has(error.code)) void queryClient.invalidateQueries({ queryKey: staffKeys.overview() });
  };

  const hireMutation = useMutation({
    mutationKey: staffMutations.hire,
    mutationFn: (workers: number) => hireStaff(workers),
    onSuccess: (accepted) => {
      seeds.current.set(accepted.requestId, accepted);
      setFollowed(accepted.requestId);
      void queryClient.invalidateQueries({ queryKey: staffKeys.overview() });
      void queryClient.invalidateQueries({ queryKey: homeKeys.all });
    },
    onError: onStaleError
  });
  const hiringInFlight = useMutationState({ filters: { mutationKey: staffMutations.hire, status: "pending" } }).length > 0;

  const retireMutation = useMutation({
    mutationKey: staffMutations.retire,
    mutationFn: (workers: number) => retireStaff(workers),
    onSuccess: (staff) => {
      queryClient.setQueryData<Staff>(staffKeys.overview(), staff);
      void queryClient.invalidateQueries({ queryKey: homeKeys.all });
    },
    onError: onStaleError
  });
  const retiring = useMutationState({ filters: { mutationKey: staffMutations.retire, status: "pending" } }).length > 0;

  const { mutateAsync: hireAsync } = hireMutation;
  const hire = useCallback(
    async (workers: number): Promise<ApiError | null> => {
      try {
        await hireAsync(workers);
        return null;
      } catch (error) {
        return toApiError(error, "Could not hire the workers.");
      }
    },
    [hireAsync]
  );

  const { mutateAsync: retireAsync } = retireMutation;
  const retire = useCallback(
    async (workers: number): Promise<ApiError | null> => {
      try {
        await retireAsync(workers);
        return null;
      } catch (error) {
        return toApiError(error, "Could not retire the workers.");
      }
    },
    [retireAsync]
  );

  const { recheck: recheckId } = polling;
  const recheck = useCallback(() => {
    if (followed) recheckId(followed);
  }, [followed, recheckId]);

  const hiring: FollowedHiring | null = current ? { hiring: current, slow: polling.slow.has(current.requestId) && !currentSettled } : null;
  const waiting = (current !== null && !currentSettled) || (pending !== null && pending.requestId !== current?.requestId);

  const { refetch } = query;
  const state: StaffState = query.data
    ? { status: "ready", staff: query.data }
    : query.isError && !query.isFetching
      ? { status: "error", error: toApiError(query.error, "Could not load your staff."), reload: () => void refetch() }
      : { status: "loading" };

  return { state, hiring, hiringBusy: hiringInFlight || waiting, retiring, hire, retire, recheck };
}
