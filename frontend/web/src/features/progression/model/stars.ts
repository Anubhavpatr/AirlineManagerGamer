import { formatAmount } from "../../../shared/lib/format";
import { NextThreshold, Tier, TIERS } from "../api/progressionApi";

/** Tier names are ours (brief section A): 0 stars, 1–3, 4–6, 7–10. */
export const TIER_LABELS: Record<Tier, string> = { NONE: "No stars", REGIONAL: "Regional", CONTINENTAL: "Continental", GLOBAL: "Global" };

/** The tier of a star count, as the server computes it (used when only the stars are known). */
export function tierOfStars(stars: number): Tier {
  if (stars >= 7) return "GLOBAL";
  if (stars >= 4) return "CONTINENTAL";
  if (stars >= 1) return "REGIONAL";
  return "NONE";
}

/** "no stars yet" (0, null or unknown), "1 star", "3 stars". */
export function starsLabel(stars: number | null | undefined): string {
  if (stars === null || stars === undefined || stars <= 0) return "no stars yet";
  return stars === 1 ? "1 star" : `${stars} stars`;
}

export interface StarsView {
  /** 0 when unknown. */
  stars: number;
  /** "★ 3" or "no stars yet". */
  text: string;
  /** Null with no stars: no tier badge. */
  tierLabel: string | null;
  tier: Tier;
  /** The whole sentence for screen readers. */
  label: string;
}

const isTier = (value: string | null | undefined): value is Tier => (TIERS as readonly string[]).includes(value ?? "");

/**
 * The stars-and-tier badge; a missing block or 0 stars reads "no stars yet". An unknown or missing
 * tier is derived from the stars.
 */
export function starsView(stars: number | null | undefined, tier: string | null | undefined): StarsView {
  const count = stars && stars > 0 ? stars : 0;
  const t: Tier = isTier(tier) ? tier : tierOfStars(count);
  if (count === 0) return { stars: 0, text: "no stars yet", tierLabel: null, tier: "NONE", label: "Standing: no stars yet" };
  return { stars: count, text: `★ ${count}`, tierLabel: TIER_LABELS[t], tier: t, label: `Standing: ${starsLabel(count)}, ${TIER_LABELS[t]} tier` };
}

/** "4 stars at a 7-day average of 100,000 cash per day (64,000 to go)." or the top-level sentence. */
export function nextThresholdText(next: NextThreshold | null, sevenDayAverage: number): string {
  if (next === null) return "You have reached the highest star level.";
  const missing = Math.max(0, next.threshold - sevenDayAverage);
  return `${starsLabel(next.stars).replace(/^./, (c) => c.toUpperCase())} at a 7-day average of ${formatAmount(next.threshold)} cash per day (${formatAmount(missing)} to go).`;
}
