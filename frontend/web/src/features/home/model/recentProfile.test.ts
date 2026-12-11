import { describe, expect, it } from "vitest";
import { HomeDashboardV1 } from "../api/homeApi";
import { withRecentProfile } from "./recentProfile";

const dashboard: HomeDashboardV1 = {
  player: { id: "p", displayName: "pilot1", avatarUrl: null, rank: 1 },
  airline: null,
  wallet: null,
  gameTime: null,
  routes: [],
  badges: { tasks: 0, research: 0, lottery: 0, stock: 0 }
};

describe("withRecentProfile", () => {
  it("overlays the saved name and avatar, keeping the rest", () => {
    const result = withRecentProfile(dashboard, { displayName: "Sky Captain", avatarUrl: "https://img.example/a.png" });
    expect(result.player).toEqual({ id: "p", displayName: "Sky Captain", avatarUrl: "https://img.example/a.png", rank: 1 });
  });

  it("returns the dashboard unchanged without a recent profile, a player, or a difference", () => {
    expect(withRecentProfile(dashboard, null)).toBe(dashboard);
    const noPlayer = { ...dashboard, player: null };
    expect(withRecentProfile(noPlayer, { displayName: "x", avatarUrl: null })).toBe(noPlayer);
    expect(withRecentProfile(dashboard, { displayName: "pilot1", avatarUrl: null })).toBe(dashboard);
  });
});
