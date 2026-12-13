/** Which way the ranking position moved: a lower position number is better (up). */
export type TrendDirection = "up" | "down" | "same" | "none";

export interface Trend {
  direction: TrendDirection;
  /** Places gained or lost (always >= 0). */
  places: number;
  /** "▲ 2", "▼ 1", "=", "" (no arrow). */
  arrow: string;
  /** Words for screen readers, "" without a previous position. */
  label: string;
}

/** The trend from `previous` to `position`; no arrow when either is unknown. */
export function trendOf(position: number | null | undefined, previous: number | null | undefined): Trend {
  if (position == null || previous == null) return { direction: "none", places: 0, arrow: "", label: "" };
  const places = Math.abs(previous - position);
  if (previous > position) return { direction: "up", places, arrow: `▲ ${places}`, label: `up ${placesText(places)} over 7 days` };
  if (previous < position) return { direction: "down", places, arrow: `▼ ${places}`, label: `down ${placesText(places)} over 7 days` };
  return { direction: "same", places: 0, arrow: "=", label: "unchanged over 7 days" };
}

function placesText(n: number): string {
  return n === 1 ? "1 place" : `${n} places`;
}

/**
 * The previous position of Home's 7-day trend (decision 6): the oldest listed position when there
 * are at least two, else null.
 */
export function previousPositionOf(positions: ReadonlyArray<{ position?: number | null }> | null | undefined): number | null {
  if (!positions || positions.length < 2) return null;
  return positions[0]?.position ?? null;
}

/** 1 → "1st", 2 → "2nd", 11 → "11th", 23 → "23rd". */
export function ordinal(n: number): string {
  const mod100 = n % 100;
  if (mod100 >= 11 && mod100 <= 13) return `${n}th`;
  switch (n % 10) {
    case 1:
      return `${n}st`;
    case 2:
      return `${n}nd`;
    case 3:
      return `${n}rd`;
    default:
      return `${n}th`;
  }
}
