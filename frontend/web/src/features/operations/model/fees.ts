import { Study } from "../api/operationsApi";

export type FeeView = { discounted: false; cost: number } | { discounted: true; cost: number; baseCost: number; percent: number };

/**
 * How a study's fee is shown (round 8): with the research discount when `discountPercent > 0` and
 * the base fee is known (base struck through, then the charged `cost` and the percent); otherwise
 * the plain `cost`.
 */
export function feeView(study: Pick<Study, "cost" | "baseCost" | "discountPercent">): FeeView {
  const percent = study.discountPercent ?? 0;
  const base = study.baseCost ?? null;
  if (percent > 0 && base !== null) return { discounted: true, cost: study.cost, baseCost: base, percent };
  return { discounted: false, cost: study.cost };
}
