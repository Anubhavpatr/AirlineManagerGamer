import { formatAmount } from "../../../shared/lib/format";
import { signedAmount } from "../../operations/model/profit";

/** One day of a 7-day strip: the bar (structural profit, null = missing) and an optional marker (flown profit). */
export interface StripPoint {
  gameDay: string;
  /** Null draws the day as missing. */
  bar: number | null;
  /** Null or absent: no marker. */
  marker?: number | null;
}

export interface StripBar {
  gameDay: string;
  missing: boolean;
  /** Bottom edge and height in % of the strip height. */
  bottomPct: number;
  heightPct: number;
  tone: "gain" | "loss" | "even";
  /** Marker line position in % from the bottom, or null. */
  markerPct: number | null;
}

export interface StripLayout {
  /** The zero line in % from the bottom. */
  baselinePct: number;
  bars: StripBar[];
}

const round = (n: number) => Math.round(n * 100) / 100;

/**
 * Scaling of the 7-day strip (decision 7): one scale for bars and markers; the zero baseline sits at
 * `maxNegative / (maxPositive + maxNegative)` of the height, gains rise from it and losses hang below
 * it. With only gains the baseline is at the bottom, with only losses at the top; all zero (or all
 * missing) gives a flat strip at the bottom.
 */
export function stripLayout(points: ReadonlyArray<StripPoint>): StripLayout {
  const values = points.flatMap((p) => [p.bar, p.marker ?? null]).filter((v): v is number => v !== null);
  const maxPositive = Math.max(0, ...values);
  const maxNegative = Math.max(0, ...values.map((v) => -v));
  const range = maxPositive + maxNegative;
  const baselinePct = range === 0 ? 0 : round((maxNegative / range) * 100);
  const toPct = (v: number) => (range === 0 ? 0 : round(baselinePct + (v / range) * 100));

  const bars = points.map((p): StripBar => {
    const markerPct = p.marker == null ? null : toPct(p.marker);
    if (p.bar === null) return { gameDay: p.gameDay, missing: true, bottomPct: baselinePct, heightPct: 0, tone: "even", markerPct };
    const top = toPct(p.bar);
    return {
      gameDay: p.gameDay,
      missing: false,
      bottomPct: Math.min(baselinePct, top),
      heightPct: round(Math.abs(top - baselinePct)),
      tone: p.bar > 0 ? "gain" : p.bar < 0 ? "loss" : "even",
      markerPct
    };
  });
  return { baselinePct, bars };
}

/**
 * The strip as text (its accessible name): "Structural profit over 7 game days: 2066-09-05 +12,000
 * (flown +15,000); 2066-09-06 no result; …".
 */
export function stripDescription(points: ReadonlyArray<StripPoint>, markerName = "flown"): string {
  if (points.length === 0) return "No game day results yet.";
  const days = points.map((p) => {
    const bar = p.bar === null ? "no result" : `${signedAmount(p.bar)} cash`;
    const marker = p.marker == null ? "" : ` (${markerName} ${signedAmount(p.marker)})`;
    return `${p.gameDay} ${bar}${marker}`;
  });
  return `Structural profit over ${points.length} game ${points.length === 1 ? "day" : "days"}: ${days.join("; ")}.`;
}

/** "7-day average 12,000 cash per day" (negative with a minus sign). */
export function averageText(average: number): string {
  return `${average < 0 ? "−" : ""}${formatAmount(Math.abs(average))} cash per day`;
}
