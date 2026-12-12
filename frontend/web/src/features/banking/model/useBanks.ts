import { useQuery } from "@tanstack/react-query";
import { ApiError, toApiError } from "../../../shared/api/ApiError";
import { Bank, listBanks } from "../api/bankingApi";
import { bankingKeys } from "./queryKeys";

export type BanksState = { status: "loading" } | { status: "error"; error: ApiError; reload: () => void } | { status: "ready"; banks: Bank[] };

/** The banks with today's rate and what each still lends (`STALE_TIME.live`: the rate and limits change). */
export function useBanks(): BanksState {
  const query = useQuery({ queryKey: bankingKeys.banks.list(), queryFn: () => listBanks() });
  if (query.data) return { status: "ready", banks: query.data };
  if (query.isError && !query.isFetching) return { status: "error", error: toApiError(query.error, "Could not load the banks."), reload: () => void query.refetch() };
  return { status: "loading" };
}
