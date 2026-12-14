import { z } from "zod";
import { httpGet } from "../../../shared/api/httpClient";

/**
 * Home screen response contract v1 (ARCHITECTURE.md section 6). Versioned with the backend:
 * change both together. Sections without a source yet are null (airline, gameTime) or empty
 * (routes, badges at 0); player / wallet are null until their first event is projected.
 */
const PlayerSchema = z.object({
  id: z.string(),
  displayName: z.string(),
  avatarUrl: z.string().nullable(),
  rank: z.number().int().nullable()
});

const AirlineSchema = z.object({ name: z.string(), hubIata: z.string() });

const WalletSchema = z.object({
  cash: z.number(),
  credits: z.number(),
  prestige: z.number(),
  researchPoints: z.number()
});

const GameTimeSchema = z.object({ now: z.string(), speed: z.number() });

const HomeRouteSchema = z.object({
  id: z.string(),
  from: z.string(),
  to: z.string(),
  fromLat: z.number(),
  fromLon: z.number(),
  toLat: z.number(),
  toLon: z.number()
});

const BadgesSchema = z.object({
  tasks: z.number().int(),
  research: z.number().int(),
  lottery: z.number().int(),
  stock: z.number().int()
});

/**
 * Counts behind the Home Fleet button. `onOrder` (round 6, additive): paid aircraft still on their
 * way; optional so a home-view without the field still parses (treated as 0).
 */
export const HomeFleetSchema = z.object({ aircraft: z.number().int(), unassigned: z.number().int(), onOrder: z.number().int().min(0).optional() });
export type HomeFleet = z.infer<typeof HomeFleetSchema>;

/** A hub as the Home read model knows it. */
export const HomeHubSchema = z.object({
  hubId: z.string(),
  iata: z.string(),
  latitude: z.number(),
  longitude: z.number()
});
export type HomeHub = z.infer<typeof HomeHubSchema>;

/**
 * The latest settled (or unpaid) game day of operations (round 7, ADR 0023/0024). `unpaid` is a flag
 * or the unpaid amount (the brief does not say which, decision 11 of agent-opsui): both parse.
 * On an unpaid day home-view sends `revenue` and `costs` as null (DailyResultUnpaid carries only the
 * amount, ADR 0023): they are nullable, or the whole Home response would fail to parse.
 */
/**
 * One of the last seven game days (round 9, brief B6), oldest first: the flown `profit` and the
 * `structuralProfit` (null for round 7/8 events). Every field null-tolerant (brief section C).
 */
export const HomeResultDaySchema = z.object({
  gameDay: z.string(),
  profit: z.number().int().nullable().optional(),
  structuralProfit: z.number().int().nullable().optional()
});
export type HomeResultDay = z.infer<typeof HomeResultDaySchema>;

export const HomeOperationsSchema = z.object({
  gameDay: z.string(),
  revenue: z.number().int().nullable(),
  costs: z.number().int().nullable(),
  profit: z.number().int(),
  unpaid: z.union([z.boolean(), z.number().int().min(0)]),
  /** Additive (round 9): the last seven game days; missing or null = no strip. */
  lastSevenDays: z.array(HomeResultDaySchema).nullable().optional()
});
export type HomeOperations = z.infer<typeof HomeOperationsSchema>;

/**
 * Stars and ranking (round 9, brief B6, ADR 0032): null until the first progression event;
 * `position` and `players` null until the first ranking. Every field optional and nullable
 * (brief section C), so a partial block still parses.
 */
export const HomeStandingSchema = z.object({
  stars: z.number().int().min(0).max(10).nullable().optional(),
  /** A string, not the enum: an unknown tier must not fail the whole Home read (the badge then derives it from the stars). */
  tier: z.string().nullable().optional(),
  sevenDayAverage: z.number().int().nullable().optional(),
  gameDay: z.string().nullable().optional(),
  position: z.number().int().min(1).nullable().optional(),
  players: z.number().int().min(0).nullable().optional(),
  positions: z.array(z.object({ gameDay: z.string(), position: z.number().int().min(1).nullable().optional() })).nullable().optional()
});
export type HomeStanding = z.infer<typeof HomeStandingSchema>;

export const HomeDashboardV1Schema = z.object({
  player: PlayerSchema.nullable(),
  airline: AirlineSchema.nullable(),
  wallet: WalletSchema.nullable(),
  gameTime: GameTimeSchema.nullable(),
  routes: z.array(HomeRouteSchema),
  badges: BadgesSchema,
  /**
   * Additive v1 field (fleet phase 6a): null until the first fleet event is projected. Optional so
   * a home-view without the field yet still parses (treated like null).
   */
  fleet: HomeFleetSchema.nullable().optional(),
  /**
   * Additive v1 field (round 4, ADR 0014): the player's open hubs, `[]` until the first
   * `HubOpened`. Missing means home-view does not know about hubs yet: treat it as "unknown",
   * not as "no hub".
   */
  hubs: z.array(HomeHubSchema).optional(),
  /**
   * Additive v1 field (round 7, brief section A point 4): null until the first daily result.
   * Optional so a home-view without it still parses (treated like null: no profit chip).
   */
  operations: HomeOperationsSchema.nullable().optional(),
  /** Additive v1 field (round 9): null until the first progression event; missing = not known (same as null). */
  standing: HomeStandingSchema.nullable().optional()
});
export type HomeDashboardV1 = z.infer<typeof HomeDashboardV1Schema>;

/** Error code while nothing has been projected for this player yet. */
export const NOT_READY = "home.not_ready";

export function getHomeDashboard(): Promise<HomeDashboardV1> {
  return httpGet("/home/me", HomeDashboardV1Schema);
}
