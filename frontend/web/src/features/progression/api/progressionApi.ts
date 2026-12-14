import { z } from "zod";
import { httpGet, httpPost } from "../../../shared/api/httpClient";

/**
 * Mirrors progression-service's HTTP API (docs/next/round-9-brief.md, section A "HTTP API"; frozen
 * for round 9). The player is taken from the JWT only. Every response is parsed with the schema next
 * to it; the types are inferred from the schemas. Nullability: decision 2 of agent-progressionui.
 */

const wholeAmount = z.number().int();

/** Star categories of the ranking filter (brief section A, ours). */
export const TIERS = ["NONE", "REGIONAL", "CONTINENTAL", "GLOBAL"] as const;
export const TierSchema = z.enum(TIERS);
export type Tier = z.infer<typeof TierSchema>;

const StarsSchema = z.number().int().min(0).max(10);

/** One game day behind the 7-day average; a day without a result is `structuralProfit 0, recorded false`. */
export const StandingDaySchema = z.object({ gameDay: z.string(), structuralProfit: wholeAmount, recorded: z.boolean() });
export type StandingDay = z.infer<typeof StandingDaySchema>;

/** The next star level and the 7-day average it needs (CASH per day). */
export const NextThresholdSchema = z.object({ stars: StarsSchema, threshold: wholeAmount });
export type NextThreshold = z.infer<typeof NextThresholdSchema>;

/**
 * `GET /progression/standing`. `days` holds exactly 7 days ending at `gameDay`, oldest first; before
 * the first result `gameDay` is null and `days` is empty. `next` is null at the top level.
 */
export const StandingSchema = z.object({
  stars: StarsSchema,
  tier: TierSchema,
  sevenDayAverage: wholeAmount,
  gameDay: z.string().nullable(),
  days: z.array(StandingDaySchema),
  next: NextThresholdSchema.nullable()
});
export type Standing = z.infer<typeof StandingSchema>;

/** One ranked player. `displayName` is the only data shown about another player. */
export const RankingEntrySchema = z.object({
  position: z.number().int().min(1),
  playerId: z.string(),
  displayName: z.string(),
  sevenDayAverage: wholeAmount,
  stars: StarsSchema,
  tier: TierSchema
});
export type RankingEntry = z.infer<typeof RankingEntrySchema>;

/** `GET /progression/ranking?tier=&page=`: one page (from 0) of 50; `me` is the player's own row or null. */
export const RankingPageSchema = z.object({
  gameDay: z.string().nullable(),
  players: z.number().int().min(0),
  page: z.number().int().min(0),
  pageSize: z.number().int().min(1),
  entries: z.array(RankingEntrySchema),
  me: RankingEntrySchema.nullable()
});
export type RankingPage = z.infer<typeof RankingPageSchema>;

/** The five passenger characteristics research points can go to (not SAFETY). */
export const POINT_CHARACTERISTICS = ["VALUE_FOR_MONEY", "COMFORT", "RELIABILITY", "ONBOARD_EXPERIENCE", "EXTRAS"] as const;
export const PointCharacteristicSchema = z.enum(POINT_CHARACTERISTICS);
export type PointCharacteristic = z.infer<typeof PointCharacteristicSchema>;

const points = z.number().int().min(0);

/** The five allocated totals. */
export const AllocatedPointsSchema = z.object({ VALUE_FOR_MONEY: points, COMFORT: points, RELIABILITY: points, ONBOARD_EXPERIENCE: points, EXTRAS: points });
export type AllocatedPoints = z.infer<typeof AllocatedPointsSchema>;

/** `GET` (and the `POST` answer of) `/progression/characteristic-points`. */
export const CharacteristicPointsSchema = z.object({
  unallocated: points,
  allocated: AllocatedPointsSchema,
  capPerCharacteristic: z.number().int().min(1),
  step: z.number().int().min(1)
});
export type CharacteristicPoints = z.infer<typeof CharacteristicPointsSchema>;

export interface Allocation {
  characteristic: PointCharacteristic;
  points: number;
}

/** Stable error codes of progression-service the client has words for. */
export const PROGRESSION_ERRORS = {
  pointsUnavailable: "progression.points_unavailable",
  characteristicCap: "progression.characteristic_cap",
  invalidPoints: "progression.invalid_points",
  invalidCharacteristic: "progression.invalid_characteristic",
  invalidTier: "progression.invalid_tier",
  invalidPage: "progression.invalid_page"
} as const;

export function getStanding(): Promise<Standing> {
  return httpGet("/progression/standing", StandingSchema);
}

/** `tier` null = all tiers (no parameter). */
export function getRanking(tier: Tier | null, page: number): Promise<RankingPage> {
  const params = new URLSearchParams();
  if (tier !== null) params.set("tier", tier);
  params.set("page", String(page));
  return httpGet(`/progression/ranking?${params.toString()}`, RankingPageSchema);
}

export function getCharacteristicPoints(): Promise<CharacteristicPoints> {
  return httpGet("/progression/characteristic-points", CharacteristicPointsSchema);
}

/** Final: allocated points are never taken back. `200` with the new state. */
export function allocatePoints(allocation: Allocation): Promise<CharacteristicPoints> {
  return httpPost("/progression/characteristic-points", allocation, CharacteristicPointsSchema);
}
