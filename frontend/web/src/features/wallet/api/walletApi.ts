import { z } from "zod";
import { httpGet } from "../../../shared/api/httpClient";

/**
 * Mirrors wallet-service's `GET /api/wallets/me` (`WalletResponse`, round 2). The player is taken
 * from the JWT only. Balances are whole units; research points are the R$ of the research tree.
 */
export const WalletSchema = z.object({
  playerId: z.string().optional(),
  cash: z.number().int(),
  credits: z.number().int(),
  prestige: z.number().int(),
  researchPoints: z.number().int()
});
export type Wallet = z.infer<typeof WalletSchema>;

export function getWallet(): Promise<Wallet> {
  return httpGet("/wallets/me", WalletSchema);
}
