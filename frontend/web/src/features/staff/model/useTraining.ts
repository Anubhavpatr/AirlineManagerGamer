import { useCallback, useEffect, useRef, useState } from "react";
import { useMutation, useMutationState, useQueryClient } from "@tanstack/react-query";
import { ApiError, toApiError } from "../../../shared/api/ApiError";
import { DEFAULT_POLL, PollTuning, usePollUntilSettled } from "../../../shared/query/usePollUntilSettled";
import { homeKeys } from "../../home/model/queryKeys";
import { operationsKeys } from "../../operations/model/queryKeys";
import { invalidateWallet } from "../../wallet/model/queryKeys";
import { getTraining, STAFF_ERRORS, Training, TrainingRequest, trainStaff } from "../api/staffApi";
import { staffKeys, staffMutations } from "./queryKeys";
import { isTrainingSettled } from "./training";

/** The followed training: seeded from the 202 (or the read model's `training.pending`), then each read. */
export interface FollowedTraining {
  training: Training;
  /** The poll gave up while the payment was still pending ("still processing"). */
  slow: boolean;
}

export interface UseTraining {
  training: FollowedTraining | null;
  /** A train request is in flight, or a training waits for the wallet. */
  busy: boolean;
  train: (request: TrainingRequest) => Promise<ApiError | null>;
  recheck: () => void;
}

/** Codes after which the counts on screen are stale: the read model is re-read. */
const STALE_CODES: ReadonlySet<string> = new Set([STAFF_ERRORS.notEnoughTrainableWorkers, STAFF_ERRORS.trainingPending]);

/**
 * Training (round 12, brief T-c, Part 3). `POST /api/staff/training` answers 202 PAYMENT_PENDING and is
 * polled with `usePollUntilSettled` on `GET /training/{id}` until TRAINED, REJECTED or TIMED_OUT; a
 * training found in the read model's `training.pending` (after a reload) is followed the same way.
 * Settled: the staff read model, the wallet and Home are invalidated; a paid training (TRAINED) also
 * invalidates the operations characteristics (the training points).
 */
export function useTraining(pending: Training | null, poll: PollTuning = DEFAULT_POLL): UseTraining {
  const queryClient = useQueryClient();
  const [followed, setFollowed] = useState<string | null>(null);
  const seeds = useRef(new Map<string, Training>());

  if (pending && !seeds.current.has(pending.requestId)) seeds.current.set(pending.requestId, pending);

  const polling = usePollUntilSettled<Training>({
    ids: followed ? [followed] : [],
    queryKey: staffKeys.training.poll,
    read: getTraining,
    isSettled: (t) => isTrainingSettled(t.status),
    seed: (id) => seeds.current.get(id) ?? null,
    onRead: (t) => {
      if (!isTrainingSettled(t.status)) return;
      void queryClient.invalidateQueries({ queryKey: staffKeys.overview() });
      if (t.status === "TRAINED") void queryClient.invalidateQueries({ queryKey: operationsKeys.characteristics() });
      // TRAINED: cash left. REJECTED / TIMED_OUT: nothing, or a late debit that is refunded. Home too.
      invalidateWallet(queryClient);
      void queryClient.invalidateQueries({ queryKey: homeKeys.all });
    },
    poll
  });

  const current = followed ? (polling.values.get(followed) ?? seeds.current.get(followed) ?? null) : null;
  const currentSettled = current !== null && isTrainingSettled(current.status);

  const pendingId = pending?.requestId ?? null;
  useEffect(() => {
    if (pendingId && pendingId !== followed && (followed === null || currentSettled)) setFollowed(pendingId);
  }, [pendingId, followed, currentSettled]);

  const mutation = useMutation({
    mutationKey: staffMutations.train,
    mutationFn: (request: TrainingRequest) => trainStaff(request),
    onSuccess: (accepted) => {
      seeds.current.set(accepted.requestId, accepted);
      setFollowed(accepted.requestId);
      void queryClient.invalidateQueries({ queryKey: staffKeys.overview() });
    },
    onError: (error) => {
      if (error instanceof ApiError && STALE_CODES.has(error.code)) void queryClient.invalidateQueries({ queryKey: staffKeys.overview() });
    }
  });
  const inFlight = useMutationState({ filters: { mutationKey: staffMutations.train, status: "pending" } }).length > 0;

  const { mutateAsync } = mutation;
  const train = useCallback(
    async (request: TrainingRequest): Promise<ApiError | null> => {
      try {
        await mutateAsync(request);
        return null;
      } catch (error) {
        return toApiError(error, "Could not start the training.");
      }
    },
    [mutateAsync]
  );

  const { recheck: recheckId } = polling;
  const recheck = useCallback(() => {
    if (followed) recheckId(followed);
  }, [followed, recheckId]);

  const training: FollowedTraining | null = current ? { training: current, slow: polling.slow.has(current.requestId) && !currentSettled } : null;
  const waiting = (current !== null && !currentSettled) || (pending !== null && pending.requestId !== current?.requestId);

  return { training, busy: inFlight || waiting, train, recheck };
}
