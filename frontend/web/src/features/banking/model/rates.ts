/** 825 → "8.25 %", 800 → "8 %", 450 → "4.5 %". */
export function formatRate(bp: number): string {
  return `${Number((bp / 100).toFixed(2))} %`;
}

/** Where the current rate sits between min (0) and max (1), clamped; 0.5 when the band is empty. */
export function gaugePosition(currentBp: number, minBp: number, maxBp: number): number {
  if (maxBp <= minBp) return 0.5;
  return Math.min(1, Math.max(0, (currentBp - minBp) / (maxBp - minBp)));
}

/** "Low", "Average" or "High" for the gauge, in thirds of the band. */
export function rateLevel(position: number): "Low" | "Average" | "High" {
  if (position < 1 / 3) return "Low";
  if (position <= 2 / 3) return "Average";
  return "High";
}

/**
 * SVG polyline points for the 7-day sparkline in a `width` × `height` box: x evenly spaced, y
 * scaled between the bank's min (bottom) and max (top) so every bank's chart reads the same way.
 * A single value sits in the middle of the box; an empty list gives "".
 */
export function sparklinePoints(values: readonly number[], minBp: number, maxBp: number, width: number, height: number): string {
  if (values.length === 0) return "";
  const step = values.length === 1 ? 0 : width / (values.length - 1);
  return values
    .map((v, i) => {
      const x = values.length === 1 ? width / 2 : i * step;
      const y = height - gaugePosition(v, minBp, maxBp) * height;
      return `${round(x)},${round(y)}`;
    })
    .join(" ");
}

const round = (n: number) => Math.round(n * 100) / 100;

/** The trend of the last days in words, for screen readers: "rising", "falling" or "steady". */
export function trendText(values: readonly number[]): string {
  if (values.length < 2) return "steady";
  const first = values[0]!;
  const last = values[values.length - 1]!;
  if (last > first) return "rising";
  if (last < first) return "falling";
  return "steady";
}
