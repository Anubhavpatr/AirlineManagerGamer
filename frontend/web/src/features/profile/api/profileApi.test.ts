import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { configureHttpClient } from "../../../shared/api/httpClient";
import { getMyProfile, PlayerProfile, PlayerProfileSchema } from "./profileApi";

const profile: PlayerProfile = {
  id: "8f9c…",
  displayName: "pilot1",
  avatarUrl: null,
  rank: 1,
  createdAt: "2026-12-11T10:00:00Z"
};

function respond(status: number, body: unknown) {
  return vi.fn().mockResolvedValue(new Response(JSON.stringify(body), { status, headers: { "Content-Type": "application/json" } }));
}

beforeEach(() => configureHttpClient({ token: () => "jwt", onUnauthorized: () => {} }));
afterEach(() => {
  vi.unstubAllGlobals();
  vi.restoreAllMocks();
});

/**
 * A profile that breaks the contract is rejected, not returned. Reading and replacing the profile,
 * the null avatar and the mapped codes are interactions in profileApi.pact.test.ts (ADR 0034, P10-c).
 */
describe("profileApi", () => {
  it("rejects a profile that breaks the contract instead of returning it", async () => {
    vi.stubGlobal("fetch", respond(200, { ...profile, rank: "three" }));
    vi.spyOn(console, "error").mockImplementation(() => {});
    await expect(getMyProfile()).rejects.toMatchObject({ code: "client.unexpected_response" });
  });
});

describe("PlayerProfileSchema", () => {
  it("accepts a profile with or without an avatar", () => {
    expect(PlayerProfileSchema.parse(profile)).toEqual(profile);
    expect(PlayerProfileSchema.parse({ ...profile, avatarUrl: "https://img.example/a.png" }).avatarUrl).toBe("https://img.example/a.png");
  });

  it("rejects a missing display name, a missing avatar field or a fractional rank", () => {
    const { displayName: _name, ...noName } = profile;
    const { avatarUrl: _avatar, ...noAvatar } = profile;
    expect(PlayerProfileSchema.safeParse(noName).success).toBe(false);
    expect(PlayerProfileSchema.safeParse(noAvatar).success).toBe(false);
    expect(PlayerProfileSchema.safeParse({ ...profile, rank: 1.5 }).success).toBe(false);
  });
});
