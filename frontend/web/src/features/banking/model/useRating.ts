import { useQuery } from "@tanstack/react-query";
import { ApiError, toApiError } from "../../../shared/api/ApiError";
import { CreditRating, getRating } from "../api/bankingApi";
import { bankingKeys } from "./queryKeys";

export type RatingState = { status: "loading" } | { status: "error"; error: ApiError; reload: () => void } | { status: "ready"; rating: CreditRating };

/** The credit rating (round 12, brief M-a, M-d): re-read on mount, on window focus and after a market loan. */
export function useRating(): RatingState {
  const query = useQuery({ queryKey: bankingKeys.rating(), queryFn: () => getRating(), refetchOnWindowFocus: true });
  if (query.data) return { status: "ready", rating: query.data };
  if (query.isError && !query.isFetching) return { status: "error", error: toApiError(query.error, "Could not load your rating."), reload: () => void query.refetch() };
  return { status: "loading" };
}
