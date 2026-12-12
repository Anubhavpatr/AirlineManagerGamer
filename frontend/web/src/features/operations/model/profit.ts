import { formatAmount } from "../../../shared/lib/format";

/** Signed whole cash: "+12,000", "−3,500" (a real minus sign), "0". */
export function signedAmount(amount: number): string {
  if (amount > 0) return `+${formatAmount(amount)}`;
  if (amount < 0) return `−${formatAmount(-amount)}`;
  return "0";
}

/** Colour of a profit figure. */
export type ProfitTone = "gain" | "loss" | "even";

export function profitTone(amount: number): ProfitTone {
  return amount > 0 ? "gain" : amount < 0 ? "loss" : "even";
}
