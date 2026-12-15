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

const amount = z.number().int().min(0);

/**
 * `GET /api/wallets/me/summary` (`CashFlowSummaryResponse`, ADR 0025): the cash flow of a period, by
 * default the last seven days. `expenses` is a positive magnitude. `category` is the wallet's code;
 * word it with `cashFlowCategoryLabel`, which reads an unknown one as "Other".
 */
export const CashFlowSummarySchema = z.object({
  from: z.string(),
  to: z.string(),
  income: amount,
  expenses: amount,
  net: z.number().int(),
  byCategory: z.array(z.object({ category: z.string(), income: amount, expenses: amount, net: z.number().int(), count: amount }))
});
export type CashFlowSummary = z.infer<typeof CashFlowSummarySchema>;

export function getCashFlowSummary(): Promise<CashFlowSummary> {
  return httpGet("/wallets/me/summary", CashFlowSummarySchema);
}

export function getWallet(): Promise<Wallet> {
  return httpGet("/wallets/me", WalletSchema);
}
