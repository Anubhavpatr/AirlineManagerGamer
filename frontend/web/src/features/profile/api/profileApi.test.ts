import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { ApiError } from "../../../shared/api/ApiError";
import { configureHttpClient } from "../../../shared/api/httpClient";
import { getMyProfile, PlayerProfile, PlayerProfileSchema, PROFILE_ERRORS, updateMyProfile } from "./profileApi";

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

describe("profileApi", () => {
  it("reads the caller's profile from GET /api/players/me with the token", async () => {
    const fetchMock = respond(200, profile);
    vi.stubGlobal("fetch", fetchMock);

    await expect(getMyProfile()).resolves.toEqual(profile);
    const [url, init] = fetchMock.mock.calls[0]!;
    expect(url).toBe("/api/players/me");
    expect(init.method).toBe("GET");
    expect(init.headers.Authorization).toBe("Bearer jwt");
  });

  it("replaces the profile with PUT /api/players/me/profile, sending a null avatar explicitly", async () => {
    const fetchMock = respond(200, { ...profile, displayName: "Sky Captain" });
    vi.stubGlobal("fetch", fetchMock);

    await expect(updateMyProfile({ displayName: "Sky Captain", avatarUrl: null })).resolves.toMatchObject({ displayName: "Sky Captain" });
    const [url, init] = fetchMock.mock.calls[0]!;
    expect(url).toBe("/api/players/me/profile");
    expect(init.method).toBe("PUT");
    expect(JSON.parse(init.body)).toEqual({ displayName: "Sky Captain", avatarUrl: null });
  });

  it("maps a rejected value to ApiError with the value object's code", async () => {
    vi.stubGlobal(
      "fetch",
      respond(400, { title: "Bad Request", detail: "Avatar URL must be an absolute https URL", code: PROFILE_ERRORS.invalidAvatarUrl })
    );

    const error = await updateMyProfile({ displayName: "pilot1", avatarUrl: "http://x" }).catch((e) => e);
    expect(error).toBeInstanceOf(ApiError);
    expect(error).toMatchObject({ status: 400, code: "player.invalid_avatar_url", detail: "Avatar URL must be an absolute https URL" });
  });

  it("maps the not-yet-created player to player.not_found", async () => {
    vi.stubGlobal("fetch", respond(404, { detail: "No player exists for id x", code: PROFILE_ERRORS.notFound }));
    await expect(getMyProfile()).rejects.toMatchObject({ status: 404, code: "player.not_found" });
  });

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
