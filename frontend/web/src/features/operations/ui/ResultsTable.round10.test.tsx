import { afterEach, describe, expect, it } from "vitest";
import { cleanup, render, screen, within } from "@testing-library/react";
import { DailyResultSchema } from "../api/operationsApi";
import { dailyResult } from "../testing/fixtures";
import { hasPayroll, ResultsTable, STRUCTURAL_PROFIT_TEXT } from "./ResultsTable";

/** Round 10 (brief B1): the payroll column and the structural profit explanation. */
afterEach(cleanup);

describe("DailyResultSchema payroll (additive)", () => {
  it("parses it present, null and absent; rejects a fractional amount", () => {
    expect(DailyResultSchema.parse(dailyResult({ payroll: 4_800 })).payroll).toBe(4_800);
    expect(DailyResultSchema.parse(dailyResult({ payroll: null })).payroll).toBeNull();
    expect(DailyResultSchema.parse(dailyResult()).payroll).toBeUndefined();
    expect(DailyResultSchema.safeParse({ ...dailyResult(), payroll: 1.5 }).success).toBe(false);
  });
});

describe("ResultsTable payroll column", () => {
  it("appears when any day carries a payroll; a day without one shows a dash", () => {
    const results = [dailyResult({ gameDay: "2066-09-11", loanCharges: 3_000, payroll: 4_800, structuralProfit: 117_200 }), dailyResult({ gameDay: "2066-09-10", payroll: null })];
    expect(hasPayroll(results)).toBe(true);
    render(<ResultsTable results={results} routeNames={new Map()} />);
    expect(screen.getByRole("columnheader", { name: "Payroll" })).toBeTruthy();
    expect(within(screen.getByTestId("result-2066-09-11")).getByText("4,800")).toBeTruthy();
    expect(within(screen.getByTestId("result-2066-09-10")).getAllByText("not known").length).toBeGreaterThan(0);
    expect(screen.getByText(STRUCTURAL_PROFIT_TEXT)).toBeTruthy();
    expect(STRUCTURAL_PROFIT_TEXT).toContain("revenue minus costs, loan charges and payroll");
  });

  it("is absent when no day carries a payroll (absent or null)", () => {
    const results = [dailyResult(), dailyResult({ gameDay: "2066-09-10", payroll: null })];
    expect(hasPayroll(results)).toBe(false);
    render(<ResultsTable results={results} routeNames={new Map()} />);
    expect(screen.queryByRole("columnheader", { name: "Payroll" })).toBeNull();
    expect(screen.queryByText(STRUCTURAL_PROFIT_TEXT)).toBeNull();
  });
});
