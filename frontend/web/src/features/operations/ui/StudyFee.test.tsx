import { describe, expect, it } from "vitest";
import { render, screen } from "@testing-library/react";
import { StudyAcceptedSchema, StudySchema } from "../api/operationsApi";
import { study } from "../testing/fixtures";
import { StudyFee, StudyPanel } from "./StudyPanel";
import { feeView } from "../model/fees";

describe("feeView: the research discount on a study fee", () => {
  it("shows the discount only when discountPercent > 0 and the base fee is known", () => {
    expect(feeView({ cost: 7_000, baseCost: 10_000, discountPercent: 30 })).toEqual({ discounted: true, cost: 7_000, baseCost: 10_000, percent: 30 });
    expect(feeView({ cost: 10_000, baseCost: 10_000, discountPercent: 0 })).toEqual({ discounted: false, cost: 10_000 });
    expect(feeView({ cost: 7_000, baseCost: null, discountPercent: 30 })).toEqual({ discounted: false, cost: 7_000 });
    expect(feeView({ cost: 5_000 })).toEqual({ discounted: false, cost: 5_000 });
  });

  it("the study schemas accept baseCost and discountPercent, null or absent, and reject a negative discount", () => {
    expect(StudyAcceptedSchema.safeParse({ studyId: "s", status: "PENDING_PAYMENT", cost: 7_000, baseCost: 10_000, discountPercent: 30 }).success).toBe(true);
    expect(StudyAcceptedSchema.safeParse({ studyId: "s", status: "PENDING_PAYMENT", cost: 7_000, baseCost: null, discountPercent: null }).success).toBe(true);
    expect(StudySchema.safeParse(study({ baseCost: 10_000, discountPercent: 30 })).success).toBe(true);
    expect(StudySchema.safeParse({ ...study(), discountPercent: -5 }).success).toBe(false);
  });
});

describe("discounted fee display", () => {
  it("strikes the base fee through and shows the charged fee with the percent", () => {
    render(<StudyFee study={{ cost: 7_000, baseCost: 10_000, discountPercent: 30 }} />);
    expect(screen.getByText("10,000").tagName).toBe("S");
    expect(screen.getByText("7,000 cash")).toBeTruthy();
    expect(screen.getByText("−30 %")).toBeTruthy();
    expect(screen.getByLabelText("7,000 cash instead of 10,000, 30 % research discount")).toBeTruthy();
  });

  it("shows the plain fee without a discount", () => {
    const { container } = render(<StudyFee study={{ cost: 5_000, baseCost: 5_000, discountPercent: 0 }} />);
    expect(container.textContent).toBe("5,000 cash");
    expect(container.querySelector("s")).toBeNull();
  });

  it("shows it while the study is paid and on its result", () => {
    const noop = () => {};
    const pending = study({ kind: "AUDIT", status: "PENDING_PAYMENT", result: null, gameDay: null, ageGameDays: null, cost: 21_000, baseCost: 30_000, discountPercent: 30 });
    const { rerender } = render(
      <StudyPanel from="DXB" to="LHR" draftFares={null} state={{ study: pending, slow: false, requesting: false, error: null }} onSimulate={noop} onAudit={noop} onRecheck={noop} />
    );
    expect(screen.getByRole("status").textContent).toMatch(/Paying 30,000 21,000 cash −30 %/);
    rerender(
      <StudyPanel
        from="DXB"
        to="LHR"
        draftFares={null}
        state={{ study: study({ kind: "AUDIT", cost: 21_000, baseCost: 30_000, discountPercent: 30 }), slow: false, requesting: false, error: null }}
        onSimulate={noop}
        onAudit={noop}
        onRecheck={noop}
      />
    );
    expect(screen.getByText("30,000").tagName).toBe("S");
    expect(screen.getByText("21,000 cash")).toBeTruthy();
  });
});
