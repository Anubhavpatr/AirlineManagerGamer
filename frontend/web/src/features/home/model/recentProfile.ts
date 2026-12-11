import { HomeDashboardV1 } from "../api/homeApi";

/** A profile the player just saved elsewhere (the Profile page), as Home needs it. */
export interface RecentProfile {
  displayName: string;
  avatarUrl: string | null;
}

/**
 * The dashboard is projected from events and may lag a just-saved profile by up to about a
 * second. Shows the saved values optimistically: they are what the projection is converging to.
 */
export function withRecentProfile(dashboard: HomeDashboardV1, recent: RecentProfile | null | undefined): HomeDashboardV1 {
  if (!recent || !dashboard.player) return dashboard;
  const { player } = dashboard;
  if (player.displayName === recent.displayName && player.avatarUrl === recent.avatarUrl) return dashboard;
  return { ...dashboard, player: { ...player, displayName: recent.displayName, avatarUrl: recent.avatarUrl } };
}
