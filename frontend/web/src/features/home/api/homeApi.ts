import { request } from "../../../shared/api/httpClient";

/**
 * Home screen response contract v1 (ARCHITECTURE.md section 6). Versioned with the backend:
 * change both together. Sections without a source yet are null (airline, gameTime) or empty
 * (routes, badges at 0); player / wallet are null until their first event is projected.
 */
export interface HomeDashboardV1 {
  player: { id: string; displayName: string; avatarUrl: string | null; rank: number | null } | null;
  airline: { name: string; hubIata: string } | null;
  wallet: { cash: number; credits: number; prestige: number; researchPoints: number } | null;
  gameTime: { now: string; speed: number } | null;
  routes: Array<{
    id: string;
    from: string;
    to: string;
    fromLat: number;
    fromLon: number;
    toLat: number;
    toLon: number;
  }>;
  badges: { tasks: number; research: number; lottery: number; stock: number };
  /**
   * Additive v1 field (fleet phase 6a): null until the first fleet event is projected. Optional so
   * a home-view without the field yet still type-checks at runtime (treated like null).
   */
  fleet?: HomeFleet | null;
  /**
   * Additive v1 field (round 4, ADR 0014): the player's open hubs, `[]` until the first
   * `HubOpened`. Missing means home-view does not know about hubs yet: treat it as "unknown",
   * not as "no hub".
   */
  hubs?: HomeHub[];
}

/** A hub as the Home read model knows it. */
export interface HomeHub {
  hubId: string;
  iata: string;
  latitude: number;
  longitude: number;
}

/** Counts behind the Home Fleet button. */
export interface HomeFleet {
  aircraft: number;
  unassigned: number;
}

/** Error code while nothing has been projected for this player yet. */
export const NOT_READY = "home.not_ready";

export function getHomeDashboard(): Promise<HomeDashboardV1> {
  return request<HomeDashboardV1>("GET", "/home/me");
}
