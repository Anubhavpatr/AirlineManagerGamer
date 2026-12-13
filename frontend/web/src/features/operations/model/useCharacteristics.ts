import { useCallback } from "react";
import { useMutation, useMutationState, useQuery, useQueryClient } from "@tanstack/react-query";
import { ApiError, toApiError } from "../../../shared/api/ApiError";
import { STALE_TIME } from "../../../shared/query/queryClient";
import { Characteristics, getCharacteristics, setSpending } from "../api/operationsApi";
import { operationsKeys, operationsMutations } from "./queryKeys";
import { Loadable } from "./useOperations";

/**
 * The characteristics read model (round 9). No polling: re-read on mount, on window focus and after
 * an allocation or a spending change invalidates it (decision 4).
 */
export function useCharacteristics(): Loadable<Characteristics> {
  const query = useQuery({ queryKey: operationsKeys.characteristics(), queryFn: () => getCharacteristics(), staleTime: STALE_TIME.live, refetchOnWindowFocus: true });
  if (query.isPending) return { status: "loading" };
  if (query.isError || query.data === undefined) return { status: "error", error: toApiError(query.error, "Could not load the characteristics."), reload: () => void query.refetch() };
  return { status: "ready", data: query.data };
}

export interface UseSetSpending {
  /** Resolves to the server's rejection, or null once saved. */
  save: (level: number) => Promise<ApiError | null>;
  saving: boolean;
}

/**
 * `PUT /operations/spending`. The answer replaces the characteristics; the route markets are
 * invalidated (their estimates depend on the costs), decision 5.
 */
export function useSetSpending(): UseSetSpending {
  const queryClient = useQueryClient();
  const { mutateAsync } = useMutation({
    mutationKey: operationsMutations.setSpending,
    mutationFn: (level: number) => setSpending(level),
    onSuccess: (characteristics) => {
      queryClient.setQueryData(operationsKeys.characteristics(), characteristics);
      void queryClient.invalidateQueries({ queryKey: operationsKeys.characteristics(), refetchType: "none" });
      void queryClient.invalidateQueries({ queryKey: operationsKeys.routes.all });
    },
    onError: (error) => {
      // A cooldown means our copy is out of date: read it again.
      if (error instanceof ApiError && error.status === 409) void queryClient.invalidateQueries({ queryKey: operationsKeys.characteristics() });
    }
  });
  const saving = useMutationState({ filters: { mutationKey: operationsMutations.setSpending, status: "pending" } }).length > 0;
  const save = useCallback(
    (level: number) =>
      mutateAsync(level).then(
        () => null,
        (error: unknown) => toApiError(error, "Could not change the spending level.")
      ),
    [mutateAsync]
  );
  return { save, saving };
}
