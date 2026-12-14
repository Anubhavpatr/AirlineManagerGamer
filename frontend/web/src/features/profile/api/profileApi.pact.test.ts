// @vitest-environment node
import { MatchersV3 } from "@pact-foundation/pact";
import { describe, expect, it } from "vitest";
import {
  authHeaders,
  JSON_HEADERS,
  PACT_PLAYER_ID,
  playerState,
  problem,
  PROBLEM_HEADERS,
  useMockServer,
  webPact
} from "../../../shared/testing/pact/webPact";
import { getMyProfile, PROFILE_ERRORS, updateMyProfile, type UpdateProfileRequest } from "./profileApi";

/**
 * Consumer pact `web` -> `player-service` (ADR 0034): the profile page and the Home badge. One
 * interaction per mapped error code and for `avatarUrl` null (the badge shows initials then).
 */
const { regex, integer, string } = MatchersV3;
const pact = webPact("player-service");

const AVATAR = "https://cdn.example.com/a/pilot1.png";
const profile = (avatarUrl: unknown) => ({
  id: string(PACT_PLAYER_ID),
  displayName: string("Skyward"),
  avatarUrl,
  rank: integer(3),
  createdAt: regex("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}(\\.\\d+)?Z", "2026-12-11T04:14:51Z")
});

describe("web -> player-service", () => {
  it("GET profile", async () => {
    await pact
      .addInteraction()
      .given(playerState("has a profile with an avatar"))
      .uponReceiving("GET /api/players/me")
      .withRequest("GET", "/api/players/me", (b) => b.headers(authHeaders()))
      .willRespondWith(200, (b) => b.headers(JSON_HEADERS).jsonBody(profile(string(AVATAR))))
      .executeTest(async (server) => {
        useMockServer(server);
        const me = await getMyProfile();
        expect(me).toEqual({ id: PACT_PLAYER_ID, displayName: "Skyward", avatarUrl: AVATAR, rank: 3, createdAt: "2026-12-11T04:14:51Z" });
      });
  });

  it("GET profile: avatarUrl null", async () => {
    await pact
      .addInteraction()
      .given(playerState("has a profile without an avatar"))
      .uponReceiving("GET /api/players/me: avatarUrl null")
      .withRequest("GET", "/api/players/me", (b) => b.headers(authHeaders()))
      .willRespondWith(200, (b) => b.headers(JSON_HEADERS).jsonBody(profile(null)))
      .executeTest(async (server) => {
        useMockServer(server);
        expect((await getMyProfile()).avatarUrl).toBeNull();
      });
  });

  it("GET profile: player.not_found", async () => {
    await pact
      .addInteraction()
      .given(playerState("has no profile yet"))
      .uponReceiving("GET /api/players/me: player.not_found")
      .withRequest("GET", "/api/players/me", (b) => b.headers(authHeaders()))
      .willRespondWith(404, (b) => b.headers(PROBLEM_HEADERS).jsonBody(problem(PROFILE_ERRORS.notFound)))
      .executeTest(async (server) => {
        useMockServer(server);
        await expect(getMyProfile()).rejects.toMatchObject({ status: 404, code: PROFILE_ERRORS.notFound });
      });
  });

  it("PUT profile", async () => {
    await pact
      .addInteraction()
      .given(playerState("has a profile with an avatar"))
      .uponReceiving("PUT /api/players/me/profile")
      .withRequest("PUT", "/api/players/me/profile", (b) =>
        b.headers(authHeaders(true)).jsonBody({ displayName: "Skyward", avatarUrl: AVATAR })
      )
      .willRespondWith(200, (b) => b.headers(JSON_HEADERS).jsonBody(profile(string(AVATAR))))
      .executeTest(async (server) => {
        useMockServer(server);
        const me = await updateMyProfile({ displayName: "Skyward", avatarUrl: AVATAR });
        expect(me.displayName).toBe("Skyward");
      });
  });

  it("PUT profile: avatarUrl null", async () => {
    await pact
      .addInteraction()
      .given(playerState("has a profile with an avatar"))
      .uponReceiving("PUT /api/players/me/profile: avatarUrl null")
      .withRequest("PUT", "/api/players/me/profile", (b) =>
        b.headers(authHeaders(true)).jsonBody({ displayName: "Skyward", avatarUrl: null })
      )
      .willRespondWith(200, (b) => b.headers(JSON_HEADERS).jsonBody(profile(null)))
      .executeTest(async (server) => {
        useMockServer(server);
        expect((await updateMyProfile({ displayName: "Skyward", avatarUrl: null })).avatarUrl).toBeNull();
      });
  });

  const errors: Array<{ code: string; body: UpdateProfileRequest }> = [
    { code: PROFILE_ERRORS.invalidDisplayName, body: { displayName: "x", avatarUrl: null } },
    { code: PROFILE_ERRORS.invalidAvatarUrl, body: { displayName: "Skyward", avatarUrl: "http://insecure.example.com/a.png" } },
    { code: PROFILE_ERRORS.invalidRequest, body: { displayName: null as unknown as string, avatarUrl: null } }
  ];
  for (const error of errors) {
    it(`PUT profile: ${error.code}`, async () => {
      await pact
        .addInteraction()
        .given(playerState("has a profile with an avatar"))
        .uponReceiving(`PUT /api/players/me/profile: ${error.code}`)
        .withRequest("PUT", "/api/players/me/profile", (b) => b.headers(authHeaders(true)).jsonBody(error.body))
        .willRespondWith(400, (b) => b.headers(PROBLEM_HEADERS).jsonBody(problem(error.code)))
        .executeTest(async (server) => {
          useMockServer(server);
          await expect(updateMyProfile(error.body)).rejects.toMatchObject({ status: 400, code: error.code });
        });
    });
  }
});
