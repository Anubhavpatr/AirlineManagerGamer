import { afterEach, describe, expect, it, vi } from "vitest";
import { cleanup, render, screen, within } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import * as http from "../../../shared/api/httpClient";
import { CharacteristicsSchema, ForecastSchema, getForecast } from "../api/operationsApi";
import { characteristics, forecast } from "../testing/fixtures";
import { CharacteristicsPanel } from "./CharacteristicsPanel";
import { ForecastTable } from "./ForecastTable";
import { trainingPartText } from "../model/characteristics";
import { daysBetween, forecastDayLabel, marketForecastEstimate } from "../model/forecast";

/** Round 12 (brief M-c, T-f): the forecast schema, its rules and table, and the training part of the characteristics. */
afterEach(() => {
  cleanup();
  vi.restoreAllMocks();
});

describe("forecast schema", () => {
  it("accepts four days, ACTUAL or ESTIMATE yesterday, and no game day with empty days", () => {
    expect(ForecastSchema.parse(forecast()).days).toHaveLength(4);
    const estimated = forecast({ days: forecast().days.map((d) => ({ ...d, kind: "ESTIMATE" as const })) });
    expect(ForecastSchema.parse(estimated).days[0]?.kind).toBe("ESTIMATE");
    expect(ForecastSchema.parse({ gameDay: null, days: [] })).toEqual({ gameDay: null, days: [] });
  });

  it("rejects an unknown kind, a fractional amount and a missing column", () => {
    const [first, ...rest] = forecast().days;
    expect(ForecastSchema.safeParse({ ...forecast(), days: [{ ...first, kind: "GUESS" }, ...rest] }).success).toBe(false);
    expect(ForecastSchema.safeParse({ ...forecast(), days: [{ ...first, turnover: 1.5 }] }).success).toBe(false);
    const { payroll: _p, ...noPayroll } = first!;
    expect(ForecastSchema.safeParse({ ...forecast(), days: [noPayroll] }).success).toBe(false);
    // A negative structural profit is a loss, not an error.
    expect(ForecastSchema.safeParse({ ...forecast(), days: [{ ...first, structuralProfit: -2_000 }] }).success).toBe(true);
  });

  it("getForecast calls the frozen path", async () => {
    const get = vi.spyOn(http, "httpGet").mockResolvedValue(forecast());
    await getForecast();
    expect(get).toHaveBeenLastCalledWith("/operations/forecast", ForecastSchema);
  });
});

describe("forecast rules", () => {
  it("names the days relative to the game day", () => {
    expect(daysBetween("2066-12-15", "2066-12-23")).toBe(8);
    expect(daysBetween("x", "2066-12-23")).toBeNull();
    expect(forecastDayLabel("2066-12-14", "2066-12-15")).toBe("Yesterday");
    expect(forecastDayLabel("2066-12-15", "2066-12-15")).toBe("Today");
    expect(forecastDayLabel("2066-12-16", "2066-12-15")).toBe("Tomorrow");
    expect(forecastDayLabel("2066-12-23", "2066-12-15")).toBe("In 8 days");
    expect(forecastDayLabel("2066-12-23", null)).toBe("2066-12-23");
  });

  it("the market-loan estimate is the judging day's structural profit, else the latest estimate", () => {
    expect(marketForecastEstimate(forecast())).toBe(14_485);
    expect(marketForecastEstimate(forecast(), "2066-12-16")).toBe(11_985);
    expect(marketForecastEstimate(forecast(), "2066-12-30")).toBe(14_485);
    expect(marketForecastEstimate({ gameDay: null, days: [] })).toBeNull();
    expect(marketForecastEstimate(null)).toBeNull();
    expect(marketForecastEstimate(forecast({ days: [forecast().days[0]!] }))).toBeNull(); // only an ACTUAL day
  });
});

describe("ForecastTable", () => {
  it("shows four days and five columns, the settled day marked Actual", () => {
    render(<ForecastTable forecast={forecast()} />);
    const table = screen.getByTestId("forecast-table");
    expect(within(table).getAllByRole("columnheader").map((h) => h.textContent)).toEqual(["Day", "Turnover", "Flight costs", "Loan charges", "Payroll", "Structural profit"]);
    const rows = within(table).getAllByRole("row").slice(1);
    expect(rows).toHaveLength(4);
    expect(rows[0]!.getAttribute("data-kind")).toBe("ACTUAL");
    expect(within(rows[0]!).getByRole("rowheader").textContent).toBe("Yesterday (Actual)");
    expect(rows[0]!.textContent).toContain("+13,785");
    expect(within(rows[3]!).getByRole("rowheader").textContent).toBe("In 8 days (Estimate)");
  });

  it("yesterday estimated, and a loss signed", () => {
    const days = forecast().days.map((d, i) => (i === 0 ? { ...d, kind: "ESTIMATE" as const, structuralProfit: -2_500 } : d));
    render(<ForecastTable forecast={forecast({ days })} />);
    const first = within(screen.getByTestId("forecast-table")).getAllByRole("row")[1]!;
    expect(within(first).getByRole("rowheader").textContent).toBe("Yesterday (Estimate)");
    expect(first.textContent).toContain("−2,500");
  });

  it("no game day yet: an empty state", () => {
    render(<ForecastTable forecast={{ gameDay: null, days: [] }} />);
    expect(screen.getByTestId("forecast-empty").textContent).toContain("No forecast yet");
  });
});

describe("characteristics: the training part (T-f)", () => {
  it("schema: training optional, nullable, partial; negative refused", () => {
    expect(CharacteristicsSchema.parse(characteristics({ training: { RELIABILITY: 20, SAFETY: 10 } })).training).toEqual({ RELIABILITY: 20, SAFETY: 10 });
    expect(CharacteristicsSchema.parse(characteristics({ training: null })).training).toBeNull();
    expect(CharacteristicsSchema.parse(characteristics()).training).toBeUndefined();
    expect(CharacteristicsSchema.safeParse({ ...characteristics(), training: { SAFETY: -1 } }).success).toBe(false);
  });

  it("trainingPartText", () => {
    expect(trainingPartText(undefined)).toBeNull();
    expect(trainingPartText(null)).toBeNull();
    expect(trainingPartText(0)).toBeNull();
    expect(trainingPartText(20)).toBe("+20 from training");
  });

  it("the panel shows the training part when present and non-zero, SAFETY included", () => {
    render(
      <MemoryRouter>
        <CharacteristicsPanel
          characteristics={characteristics({ training: { VALUE_FOR_MONEY: 0, COMFORT: 0, RELIABILITY: 20, ONBOARD_EXPERIENCE: 0, EXTRAS: 0, SAFETY: 10 } })}
          gameClock={null}
          saving={false}
          spendingError={null}
          rejectedUntil={null}
          onSaveSpending={() => {}}
        />
      </MemoryRouter>
    );
    expect(screen.getByTestId("characteristic-RELIABILITY-training").textContent).toBe("+20 from training");
    expect(screen.getByTestId("characteristic-SAFETY-training").textContent).toBe("+10 from training");
    expect(screen.queryByTestId("characteristic-COMFORT-training")).toBeNull();
    expect(screen.getByRole("link", { name: "Staff" }).getAttribute("href")).toBe("/staff");
  });
});
