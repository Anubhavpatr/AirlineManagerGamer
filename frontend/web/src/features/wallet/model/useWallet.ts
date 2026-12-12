import { useQuery } from "@tanstack/react-query";
import { STALE_TIME } from "../../../shared/query/queryClient";
import { getWallet, Wallet } from "../api/walletApi";
import { walletKeys } from "./queryKeys";

/** The player's balances, or null while loading or when the read failed (the pages still work without them). */
export function useWallet(): Wallet | null {
  const query = useQuery({ queryKey: walletKeys.me(), queryFn: () => getWallet(), staleTime: STALE_TIME.live });
  return query.data ?? null;
}
