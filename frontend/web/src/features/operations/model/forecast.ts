import { Forecast, ForecastDay, ForecastKind } from "../api/operationsApi";

/** Plain rules of the structural forecast table (round 12, brief M-c). The server stays the authority. */

export type ForecastColumn = "turnover" | "flightCosts" | "loanCharges" | "payroll" | "structuralProfit";

/** The five columns, in the brief's order. */
export const FORECAST_COLUMNS: ReadonlyArray<{ key: ForecastColumn; label: string }> = [
  { key: "turnover", label: "Turnover" },
  { key: "flightCosts", label: "Flight costs" },
  { key: "loanCharges", label: "Loan charges" },
  { key: "payroll", label: "Payroll" },
  { key: "structuralProfit", label: "Structural profit" }
];

export const FORECAST_KIND_LABELS: Readonly<Record<ForecastKind, string>> = { ACTUAL: "Actual", ESTIMATE: "Estimate" };

const DAY_MS = 24 * 60 * 60 * 1000;

/** Whole days from `from` to `to` (ISO dates), or null when either is not a date. */
export function daysBetween(from: string, to: string): number | null {
  const a = Date.parse(`${from.slice(0, 10)}T00:00:00Z`);
  const b = Date.parse(`${to.slice(0, 10)}T00:00:00Z`);
  if (Number.isNaN(a) || Number.isNaN(b)) return null;
  return Math.round((b - a) / DAY_MS);
}

/** "Yesterday", "Today", "Tomorrow", "In 8 days", relative to the forecast's game day; the date otherwise. */
export function forecastDayLabel(gameDay: string, today: string | null): string {
  const offset = today === null ? null : daysBetween(today, gameDay);
  if (offset === null) return gameDay;
  if (offset === -1) return "Yesterday";
  if (offset === 0) return "Today";
  if (offset === 1) return "Tomorrow";
  if (offset > 1) return `In ${offset} days`;
  return `${-offset} days ago`;
}

/**
 * The estimate a market loan's forecast is prefilled with (brief Part 3): the structural profit of
 * the day the loan would be judged on (`forecastGameDay` of the quote, when known), else of the
 * latest estimated day (`today + 8`). Null when the forecast has no estimate.
 */
export function marketForecastEstimate(forecast: Forecast | null | undefined, forecastGameDay?: string | null): number | null {
  if (!forecast || forecast.days.length === 0) return null;
  if (forecastGameDay) {
    const match = forecast.days.find((d) => d.gameDay === forecastGameDay);
    if (match) return match.structuralProfit;
  }
  const estimates = forecast.days.filter((d) => d.kind === "ESTIMATE");
  if (estimates.length === 0) return null;
  const latest = estimates.reduce<ForecastDay>((a, b) => (b.gameDay > a.gameDay ? b : a), estimates[0]!);
  return latest.structuralProfit;
}

