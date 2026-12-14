import { useCallback } from "react";
import { keepPreviousData, useMutation, useMutationState, useQuery, useQueryClient } from "@tanstack/react-query";
import { ApiError, toApiError } from "../../../shared/api/ApiError";
import { STALE_TIME } from "../../../shared/query/queryClient";
import { homeKeys } from "../../home/model/queryKeys";
import { operationsKeys } from "../../operations/model/queryKeys";
import { Loadable } from "../../operations/model/useOperations";
import { Allocation, allocatePoints, CharacteristicPoints, getCharacteristicPoints, getRanking, getStanding, RankingPage, Standing, Tier } from "../api/progressionApi";
import { progressionKeys, progressionMutations } from "./queryKeys";

export type { Loadable };

function loadable<T>(query: { isPending: boolean; isError: boolean; data: T | undefined; error: unknown; refetch: () => unknown }, fallback: string): Loadable<T> {
  if (query.isPending) return { status: "loading" };
  if (query.data !== undefined && !query.isError) return { status: "ready", data: query.data };
  return { status: "error", error: toApiError(query.error, fallback), reload: () => void query.refetch() };
}

/** Read models: no polling, re-read on mount and window focus (decision 4). */
const READ_MODEL = { staleTime: STALE_TIME.live, refetchOnWindowFocus: true } as const;

export function useStanding(): Loadable<Standing> {
  const query = useQuery({ queryKey: progressionKeys.standing(), queryFn: () => getStanding(), ...READ_MODEL });
  return loadable(query, "Could not load your standing.");
}

/** One page of the ranking; the previous page stays shown while the next one loads (decision 8). */
export function useRanking(tier: Tier | null, page: number): Loadable<RankingPage> & { fetching: boolean } {
  const query = useQuery({ queryKey: progressionKeys.ranking.page(tier, page), queryFn: () => getRanking(tier, page), placeholderData: keepPreviousData, ...READ_MODEL });
  return { ...loadable(query, "Could not load the ranking."), fetching: query.isFetching };
}

export function useCharacteristicPoints(): Loadable<CharacteristicPoints> {
  const query = useQuery({ queryKey: progressionKeys.points(), queryFn: () => getCharacteristicPoints(), ...READ_MODEL });
  return loadable(query, "Could not load your research points.");
}

export interface UseAllocatePoints {
  /** Resolves to the server's rejection, or null once allocated. */
  allocate: (allocation: Allocation) => Promise<ApiError | null>;
  allocating: boolean;
}

/**
 * `POST /progression/characteristic-points` (final). The answer replaces the points; the
 * characteristics and Home are invalidated (decision 5).
 */
export function useAllocatePoints(): UseAllocatePoints {
  const queryClient = useQueryClient();
  const { mutateAsync } = useMutation({
    mutationKey: progressionMutations.allocate,
    mutationFn: (allocation: Allocation) => allocatePoints(allocation),
    onSuccess: (points) => {
      queryClient.setQueryData(progressionKeys.points(), points);
      void queryClient.invalidateQueries({ queryKey: progressionKeys.points(), refetchType: "none" });
      void queryClient.invalidateQueries({ queryKey: operationsKeys.characteristics() });
      void queryClient.invalidateQueries({ queryKey: homeKeys.all });
    },
    onError: (error) => {
      // The pool or a total changed behind our back: read it again.
      if (error instanceof ApiError && error.status === 409) void queryClient.invalidateQueries({ queryKey: progressionKeys.points() });
    }
  });
  const allocating = useMutationState({ filters: { mutationKey: progressionMutations.allocate, status: "pending" } }).length > 0;
  const allocate = useCallback(
    (allocation: Allocation) =>
      mutateAsync(allocation).then(
        () => null,
        (error: unknown) => toApiError(error, "Could not allocate the points.")
      ),
    [mutateAsync]
  );
  return { allocate, allocating };
}
