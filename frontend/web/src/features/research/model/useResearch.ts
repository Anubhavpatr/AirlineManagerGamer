import { useCallback, useState } from "react";
import { useMutation, useMutationState, useQuery, useQueryClient } from "@tanstack/react-query";
import { ApiError, toApiError } from "../../../shared/api/ApiError";
import { useWakeAt } from "../../../shared/lib/useClock";
import { DEFAULT_POLL, PollTuning, usePollUntilSettled } from "../../../shared/query/usePollUntilSettled";
import { invalidateWallet } from "../../wallet/model/queryKeys";
import { getResearch, getResearchOverview, ResearchItem, ResearchOverview, startResearch } from "../api/researchApi";
import { researchKeys, researchMutations } from "./queryKeys";
import { isResearchSettled } from "./status";
import { instantMs, researchPhase } from "./time";

/** Once a research is due, the completion job (every 15 s) flips it: read every 3 s, give up after 2 min. */
export const COMPLETION_POLL: PollTuning = { intervalMs: 3000, timeoutMs: 120_000 };

export interface ResearchPolls {
  /** While the payment is pending. */
  payment: PollTuning;
  /** Once the countdown has reached `completesAt`. */
  completion: PollTuning;
}

export const RESEARCH_POLLS: ResearchPolls = { payment: DEFAULT_POLL, completion: COMPLETION_POLL };

export type OverviewState =
  | { status: "loading" }
  | { status: "error"; error: ApiError; reload: () => void }
  | { status: "ready"; data: ResearchOverview };

export interface UseResearch {
  overview: OverviewState;
  start: (researchId: string) => Promise<ApiError | null>;
  starting: boolean;
  /** The active research's poll gave up (payment or completion slower than usual). */
  slow: boolean;
  recheck: () => void;
}

/** The overview with one item replaced by a read of it, and `active` following its status. */
export function applyRead(overview: ResearchOverview, read: ResearchItem): ResearchOverview {
  const items = overview.items.map((i) => (i.researchId === read.researchId ? { ...i, ...read } : i));
  const active = isResearchSettled(read.status)
    ? overview.active?.researchId === read.researchId
      ? null
      : overview.active
    : { researchId: read.researchId, status: read.status, completesAt: read.completesAt ?? null };
  return { ...overview, items, active };
}

/**
 * The research tree and the one active research (brief section A, D). Start answers 202; the item
 * is marked PAYMENT_PENDING in the cache at once, the wallet is invalidated (R$ leave it), and the
 * active research is followed with `usePollUntilSettled` on `GET /research/{id}`:
 * - PAYMENT_PENDING: polled with `polls.payment` until IN_PROGRESS (or back to AVAILABLE);
 * - IN_PROGRESS: nothing is read during the countdown; one re-render at `completesAt`
 *   (`useWakeAt`), then polled with `polls.completion` until DONE.
 * Each read is written into the overview; when the research settles the tree is re-read (others
 * may have unlocked) and the wallet is invalidated (a rejected debit or a refund).
 */
export function useResearch(polls: ResearchPolls = RESEARCH_POLLS): UseResearch {
  const queryClient = useQueryClient();
  const [startCount, setStartCount] = useState(0);

  const query = useQuery({ queryKey: researchKeys.overview(), queryFn: () => getResearchOverview() });
  const active = query.data?.active ?? null;

  // One re-render when the countdown ends; `now` is the wall clock as of this render.
  const now = useWakeAt(active?.status === "IN_PROGRESS" ? instantMs(active.completesAt) : null);
  const phase = researchPhase(active, now);
  const polling = phase === "payment" || phase === "completion";
  // A new poll key per phase, so the completion poll gets its own start time and timeout.
  const pollId = active && polling ? `${active.researchId}:${phase}:${startCount}` : null;

  const settle = useCallback(() => {
    void queryClient.invalidateQueries({ queryKey: researchKeys.overview() });
    invalidateWallet(queryClient);
  }, [queryClient]);

  const poll = usePollUntilSettled<ResearchItem>({
    ids: pollId ? [pollId] : [],
    queryKey: researchKeys.items.poll,
    read: (id) => getResearch(id.split(":")[0]!),
    // The payment poll stops once the wallet has answered; the completion poll once it is DONE.
    isSettled: (item) => (phase === "payment" ? item.status !== "PAYMENT_PENDING" : isResearchSettled(item.status)),
    onRead: (item) => {
      queryClient.setQueryData<ResearchOverview>(researchKeys.overview(), (old) => (old ? applyRead(old, item) : old));
      if (isResearchSettled(item.status)) settle();
    },
    poll: phase === "completion" ? polls.completion : polls.payment
  });

  const { mutateAsync } = useMutation({
    mutationKey: researchMutations.start,
    mutationFn: (researchId: string) => startResearch(researchId),
    onSuccess: (answer) => {
      queryClient.setQueryData<ResearchOverview>(researchKeys.overview(), (old) =>
        old
          ? {
              ...old,
              active: { researchId: answer.researchId, status: answer.status, completesAt: null },
              items: old.items.map((i) => (i.researchId === answer.researchId ? { ...i, status: answer.status } : i))
            }
          : old
      );
      setStartCount((n) => n + 1);
      invalidateWallet(queryClient); // the cost leaves the R$ balance
    },
    onError: (error) => {
      // research.busy / locked / already_done: the server knows better; re-read the tree.
      if (error instanceof ApiError && error.status === 409) void queryClient.invalidateQueries({ queryKey: researchKeys.overview() });
    }
  });
  const starting = useMutationState({ filters: { mutationKey: researchMutations.start, status: "pending" } }).length > 0;

  const start = useCallback(
    async (researchId: string): Promise<ApiError | null> => {
      try {
        await mutateAsync(researchId);
        return null;
      } catch (error) {
        return toApiError(error, "Could not start the research.");
      }
    },
    [mutateAsync]
  );

  const { recheck: recheckId } = poll;
  const recheck = useCallback(() => {
    if (pollId) recheckId(pollId);
  }, [pollId, recheckId]);

  const { refetch } = query;
  const overview: OverviewState = query.data
    ? { status: "ready", data: query.data }
    : query.isError && !query.isFetching
      ? { status: "error", error: toApiError(query.error, "Could not load the research tree."), reload: () => void refetch() }
      : { status: "loading" };

  return { overview, start, starting, slow: pollId !== null && poll.slow.has(pollId), recheck };
}
