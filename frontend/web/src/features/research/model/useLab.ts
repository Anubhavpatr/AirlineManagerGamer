import { useCallback, useRef, useState } from "react";
import { useMutation, useMutationState, useQuery, useQueryClient } from "@tanstack/react-query";
import { ApiError, toApiError } from "../../../shared/api/ApiError";
import { DEFAULT_POLL, PollTuning, usePollUntilSettled } from "../../../shared/query/usePollUntilSettled";
import { invalidateWallet } from "../../wallet/model/queryKeys";
import { convertResearchPoints, getLab, getLabConversion, Lab, LabConversion, LabConversionAccepted } from "../api/researchApi";
import { isConversionSettled } from "./lab";
import { researchKeys, researchMutations } from "./queryKeys";

export type LabState = { status: "loading" } | { status: "error"; error: ApiError; reload: () => void } | { status: "ready"; lab: Lab };

/** The followed conversion: seeded from the 202, then each read. `expectedCash` comes from the 202. */
export interface FollowedConversion {
  conversion: LabConversion;
  expectedCash: number;
  slow: boolean;
}

export interface UseLab {
  state: LabState;
  conversion: FollowedConversion | null;
  converting: boolean;
  convert: (rp: number) => Promise<ApiError | null>;
  recheck: () => void;
}

const fromAccepted = (a: LabConversionAccepted): LabConversion => ({ conversionId: a.conversionId, status: a.status, rp: a.rp, cash: null });

/**
 * The Lab (brief section A, "The Lab"): today's terms, one conversion a game day. The 202 seeds the
 * conversion; it is polled with `usePollUntilSettled` on `GET /lab/conversions/{id}` until
 * COMPLETED or CANCELLED. The wallet is invalidated on the 202 (R$ leave) and once it settles (cash
 * arrives, or nothing moved); the Lab terms are re-read then (`convertedToday`).
 */
export function useLab(poll: PollTuning = DEFAULT_POLL): UseLab {
  const queryClient = useQueryClient();
  const [followed, setFollowed] = useState<string | null>(null);
  const accepted = useRef(new Map<string, LabConversionAccepted>());

  const query = useQuery({ queryKey: researchKeys.lab.terms(), queryFn: () => getLab() });

  const polling = usePollUntilSettled<LabConversion>({
    ids: followed ? [followed] : [],
    queryKey: researchKeys.lab.conversion,
    read: getLabConversion,
    isSettled: (c) => isConversionSettled(c.status),
    seed: (id) => {
      const a = accepted.current.get(id);
      return a ? fromAccepted(a) : null;
    },
    onRead: (c) => {
      if (!isConversionSettled(c.status)) return;
      invalidateWallet(queryClient);
      void queryClient.invalidateQueries({ queryKey: researchKeys.lab.terms() });
    },
    poll
  });

  const { mutateAsync } = useMutation({
    mutationKey: researchMutations.convert,
    mutationFn: (rp: number) => convertResearchPoints(rp),
    onSuccess: (answer) => {
      accepted.current.set(answer.conversionId, answer);
      setFollowed(answer.conversionId);
      // Only one conversion a day: the terms say so from now on.
      queryClient.setQueryData<Lab>(researchKeys.lab.terms(), (old) => (old ? { ...old, convertedToday: true } : old));
      invalidateWallet(queryClient);
    },
    onError: (error) => {
      if (error instanceof ApiError && error.code === "research.lab_limit") void queryClient.invalidateQueries({ queryKey: researchKeys.lab.terms() });
    }
  });
  const converting = useMutationState({ filters: { mutationKey: researchMutations.convert, status: "pending" } }).length > 0;

  const convert = useCallback(
    async (rp: number): Promise<ApiError | null> => {
      try {
        await mutateAsync(rp);
        return null;
      } catch (error) {
        return toApiError(error, "Could not convert the research dollars.");
      }
    },
    [mutateAsync]
  );

  const { recheck: recheckId } = polling;
  const recheck = useCallback(() => {
    if (followed) recheckId(followed);
  }, [followed, recheckId]);

  let conversion: FollowedConversion | null = null;
  if (followed) {
    const a = accepted.current.get(followed)!;
    const c = polling.values.get(followed) ?? fromAccepted(a);
    conversion = { conversion: c, expectedCash: a.expectedCash, slow: polling.slow.has(followed) && !isConversionSettled(c.status) };
  }

  const { refetch } = query;
  const state: LabState = query.data
    ? { status: "ready", lab: query.data }
    : query.isError && !query.isFetching
      ? { status: "error", error: toApiError(query.error, "Could not load the Lab."), reload: () => void refetch() }
      : { status: "loading" };

  return { state, conversion, converting, convert, recheck };
}
