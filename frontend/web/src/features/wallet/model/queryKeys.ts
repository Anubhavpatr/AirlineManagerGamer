import { QueryClient } from "@tanstack/react-query";
import { homeKeys } from "../../home/model/queryKeys";

/** Every React Query key of the wallet feature. */
export const walletKeys = {
  all: ["wallet"] as const,
  me: () => ["wallet", "me"] as const
};

/**
 * After a write that moves money: the wallet is re-read, and so is Home, whose currency bar
 * carries the same balances (decision 1 of docs/decisions/agent-resui.md).
 */
export function invalidateWallet(queryClient: QueryClient): void {
  void queryClient.invalidateQueries({ queryKey: walletKeys.all });
  void queryClient.invalidateQueries({ queryKey: homeKeys.all });
}
