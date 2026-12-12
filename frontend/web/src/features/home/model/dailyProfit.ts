import { formatAmount } from "../../../shared/lib/format";
import { profitTone, ProfitTone, signedAmount } from "../../operations/model/profit";
import { HomeOperations } from "../api/homeApi";

export interface DailyProfitView {
  /** "+12,000" / "−3,500" / "0". */
  text: string;
  /** Green for a gain, red for a loss (and always red when unpaid), neutral at 0. */
  tone: ProfitTone;
  unpaid: boolean;
  /** The whole sentence for screen readers. */
  label: string;
}

/** `unpaid` is a flag or an amount (decision 11): either way, true when something is owed. */
export function isUnpaid(unpaid: HomeOperations["unpaid"]): boolean {
  return typeof unpaid === "boolean" ? unpaid : unpaid > 0;
}

/**
 * The Home daily profit chip from the additive `operations` block (decision 10): hidden (null)
 * while the block is null or missing.
 */
export function dailyProfitView(operations: HomeOperations | null | undefined): DailyProfitView | null {
  if (!operations) return null;
  const unpaid = isUnpaid(operations.unpaid);
  const text = signedAmount(operations.profit);
  const tone: ProfitTone = unpaid ? "loss" : profitTone(operations.profit);
  const amount = operations.profit < 0 ? `a loss of ${formatAmount(-operations.profit)} cash` : `a profit of ${formatAmount(operations.profit)} cash`;
  const owed = typeof operations.unpaid === "number" && operations.unpaid > 0 ? ` (${formatAmount(operations.unpaid)} cash)` : "";
  const label = `Daily result for game day ${operations.gameDay}: ${amount}${unpaid ? `. Unpaid${owed}: not enough cash, carried into the next day` : ""}`;
  return { text, tone, unpaid, label };
}
