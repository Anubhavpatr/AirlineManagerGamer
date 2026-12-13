import { StripPoint } from "../../progression/model/strip";
import { ordinal, previousPositionOf, Trend, trendOf } from "../../progression/model/trend";
import { HomeResultDay, HomeStanding } from "../api/homeApi";

/** Ranking position as Home shows it, or null before the first ranking. */
export interface RankingView {
  /** "3rd of 120" (or "3rd" without a player count). */
  text: string;
  trend: Trend;
  /** The whole sentence for screen readers. */
  label: string;
}

/** Null when the block or the position is missing (decision 6 for the trend). */
export function rankingView(standing: HomeStanding | null | undefined): RankingView | null {
  if (!standing || standing.position == null) return null;
  const position = standing.position;
  const of = standing.players != null ? ` of ${standing.players}` : "";
  const text = `${ordinal(position)}${of}`;
  const trend = trendOf(position, previousPositionOf(standing.positions));
  const label = `Ranking: ${text}${trend.label ? `, ${trend.label}` : ""}`;
  return { text, trend, label };
}

/**
 * Home's 7-day strip from `operations.lastSevenDays` (decision 7): structural profit as the bar
 * (null = missing), flown profit as the marker. Empty without the field.
 */
export function homeStripPoints(days: ReadonlyArray<HomeResultDay> | null | undefined): StripPoint[] {
  if (!days) return [];
  return days.map((d) => ({ gameDay: d.gameDay, bar: d.structuralProfit ?? null, marker: d.profit ?? null }));
}
