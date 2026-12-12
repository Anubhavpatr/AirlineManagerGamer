import { afterEach, describe, expect, it } from "vitest";
import { cleanup, render, screen } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { HomeOperations } from "../api/homeApi";
import { dailyProfitView } from "../model/dailyProfit";
import { DailyProfitChip } from "./DailyProfitChip";

const ops = (overrides: Partial<HomeOperations> = {}): HomeOperations => ({ gameDay: "2066-09-11", revenue: 500_000, costs: 375_000, profit: 125_000, unpaid: false, ...overrides });

function renderChip(operations: HomeOperations | null | undefined) {
  render(
    <MemoryRouter>
      <DailyProfitChip operations={operations} />
    </MemoryRouter>
  );
}

afterEach(cleanup);

describe("DailyProfitChip", () => {
  it.each([null, undefined])("is hidden while the operations block is %s", (value) => {
    renderChip(value);
    expect(screen.queryByTestId("daily-profit")).toBeNull();
  });

  it("is green with a profit and links to Operations", () => {
    renderChip(ops());
    const chip = screen.getByTestId("daily-profit");
    expect(chip.className).toContain("profit-chip--gain");
    expect(chip.textContent).toContain("+125,000");
    expect(chip.getAttribute("href")).toBe("/operations");
    expect(screen.getByRole("link", { name: "Daily result for game day 2066-09-11: a profit of 125,000 cash" })).toBeTruthy();
  });

  it("is red with a loss", () => {
    renderChip(ops({ profit: -3_000 }));
    const chip = screen.getByTestId("daily-profit");
    expect(chip.className).toContain("profit-chip--loss");
    expect(chip.textContent).toContain("−3,000");
    expect(chip.textContent).not.toContain("Unpaid");
  });

  it("warns when the day is unpaid", () => {
    renderChip(ops({ profit: -3_000, unpaid: true }));
    const chip = screen.getByTestId("daily-profit");
    expect(chip.className).toContain("profit-chip--loss");
    expect(chip.textContent).toContain("Unpaid");
    expect(chip.getAttribute("aria-label")).toMatch(/Unpaid: not enough cash/);
  });

  it("is neutral at zero", () => {
    renderChip(ops({ profit: 0 }));
    expect(screen.getByTestId("daily-profit").className).toContain("profit-chip--even");
  });
});

describe("dailyProfitView", () => {
  it("reads an unpaid amount like the flag and names it", () => {
    const view = dailyProfitView(ops({ profit: -3_000, unpaid: 3_000 }));
    expect(view).toMatchObject({ unpaid: true, tone: "loss", text: "−3,000" });
    expect(view?.label).toContain("Unpaid (3,000 cash)");
    expect(dailyProfitView(ops({ unpaid: 0 }))?.unpaid).toBe(false);
  });
});
