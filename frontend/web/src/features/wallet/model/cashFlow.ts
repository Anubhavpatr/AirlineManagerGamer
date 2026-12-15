import { z } from "zod";

/**
 * The cash-flow categories of wallet-service's `CashFlowCategory` (ADR 0025; round 8 adds `loans`
 * and `research`, round 10 adds `staff` for `staff.hiring` and `staff.payroll`, brief B3; round 13
 * adds `cargo` for `cargo.revenue` and `cargo.loss`). A
 * category this version does not know yet reads as `other`, never as an error. There is no cash-flow
 * page yet (ADR 0025's frontend follow-up); its labels live here so every screen words them alike.
 */
export const CashFlowCategorySchema = z
  .enum(["flights", "aircraft", "maintenance", "network", "studies", "refunds", "loans", "research", "staff", "cargo", "other"])
  .catch("other");
export type CashFlowCategory = z.infer<typeof CashFlowCategorySchema>;

export const CASH_FLOW_CATEGORY_LABELS: Readonly<Record<CashFlowCategory, string>> = {
  flights: "Flights",
  aircraft: "Aircraft",
  maintenance: "Maintenance",
  network: "Routes and hubs",
  studies: "Audits and studies",
  refunds: "Refunds",
  loans: "Loans",
  research: "Research",
  staff: "Staff",
  cargo: "Cargo",
  other: "Other"
};

/** The label of a category code as the wallet sends it; an unknown code reads "Other". */
export function cashFlowCategoryLabel(code: string): string {
  return CASH_FLOW_CATEGORY_LABELS[CashFlowCategorySchema.parse(code)];
}
