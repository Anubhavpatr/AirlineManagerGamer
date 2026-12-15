import { describe, expect, it } from "vitest";
import { CASH_FLOW_CATEGORY_LABELS, cashFlowCategoryLabel, CashFlowCategorySchema } from "./cashFlow";

describe("cash-flow categories", () => {
  it("labels the staff category (round 10, brief B3)", () => {
    expect(cashFlowCategoryLabel("staff")).toBe("Staff");
    expect(CashFlowCategorySchema.parse("staff")).toBe("staff");
  });

  it("labels the cargo category (round 13)", () => {
    expect(cashFlowCategoryLabel("cargo")).toBe("Cargo");
  });

  it("has a label for every category and reads an unknown one as Other", () => {
    for (const code of CashFlowCategorySchema.unwrap().options) expect(CASH_FLOW_CATEGORY_LABELS[code]).toBeTruthy();
    expect(cashFlowCategoryLabel("loans")).toBe("Loans");
    expect(cashFlowCategoryLabel("taxes")).toBe("Other");
  });
});
