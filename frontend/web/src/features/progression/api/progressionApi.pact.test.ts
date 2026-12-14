// @vitest-environment node
import { MatchersV3 } from "@pact-foundation/pact";
import { describe, expect, it } from "vitest";
import { ApiError } from "../../../shared/api/ApiError";
import {
  authHeaders,
  JSON_HEADERS,
  PACT_PLAYER_ID,
  playerLoggedIn,
  playerState,
  problem,
  PROBLEM_HEADERS,
  useMockServer,
  webPact
} from "../../../shared/testing/pact/webPact";
import {
  allocatePoints,
  getCharacteristicPoints,
  getRanking,
  getStanding,
  PROGRESSION_ERRORS,
  type Tier
} from "./progressionApi";

/**
 * Consumer pact `web` -> `progression-service` (ADR 0034): the standing, ranking and characteristic
 * points screens. Every field the zod schemas require is in the response (the screen parses all of
 * them); one interaction per nullable block the screens read and per mapped error code.
 */
const { eachLike, equal, integer, regex, string } = MatchersV3;
const pact = webPact("progression-service");

const GAME_DAY = regex("\\d{4}-\\d{2}-\\d{2}", "2026-12-13");
const TIER = regex("NONE|REGIONAL|CONTINENTAL|GLOBAL", "REGIONAL");

const day = { gameDay: GAME_DAY, structuralProfit: integer(125000), recorded: true };
const next = { stars: integer(4), threshold: integer(250000) };
const line = (position: number, playerId: string) => ({
  position: integer(position),
  playerId: string(playerId),
  displayName: string("Skyward"),
  sevenDayAverage: integer(180000),
  stars: integer(3),
  tier: TIER
});
const points = {
  unallocated: integer(20),
  allocated: {
    VALUE_FOR_MONEY: integer(0),
    COMFORT: integer(30),
    RELIABILITY: integer(0),
    ONBOARD_EXPERIENCE: integer(0),
    EXTRAS: integer(0)
  },
  capPerCharacteristic: integer(300),
  step: integer(10)
};

function getStandingWith(state: string, description: string, body: unknown) {
  return pact
    .addInteraction()
    .given(state)
    .uponReceiving(description)
    .withRequest("GET", "/api/progression/standing", (b) => b.headers(authHeaders()))
    .willRespondWith(200, (b) => b.headers(JSON_HEADERS).jsonBody(body));
}

describe("web -> progression-service", () => {
  it("GET standing", async () => {
    await getStandingWith(playerState("has a standing"), "GET /api/progression/standing", {
      stars: integer(3),
      tier: TIER,
      sevenDayAverage: integer(180000),
      gameDay: GAME_DAY,
      days: eachLike(day, 1),
      next
    }).executeTest(async (server) => {
      useMockServer(server);
      const standing = await getStanding();
      expect(standing).toEqual({
        stars: 3,
        tier: "REGIONAL",
        sevenDayAverage: 180000,
        gameDay: "2026-12-13",
        days: [{ gameDay: "2026-12-13", structuralProfit: 125000, recorded: true }],
        next: { stars: 4, threshold: 250000 }
      });
    });
  });

  it("GET standing: gameDay null", async () => {
    await getStandingWith(playerState("has no daily result yet"), "GET /api/progression/standing: gameDay null", {
      stars: integer(0),
      tier: equal("NONE"),
      sevenDayAverage: integer(0),
      gameDay: null,
      days: [],
      next
    }).executeTest(async (server) => {
      useMockServer(server);
      const standing = await getStanding();
      expect(standing.gameDay).toBeNull();
      expect(standing.days).toEqual([]);
    });
  });

  it("GET standing: next null", async () => {
    await getStandingWith(playerState("has ten stars"), "GET /api/progression/standing: next null", {
      stars: integer(10),
      tier: TIER,
      sevenDayAverage: integer(9000000),
      gameDay: GAME_DAY,
      days: eachLike(day, 1),
      next: null
    }).executeTest(async (server) => {
      useMockServer(server);
      const standing = await getStanding();
      expect(standing.next).toBeNull();
    });
  });

  function getRankingWith(state: string, description: string, query: Record<string, string>, body: unknown) {
    return pact
      .addInteraction()
      .given(state)
      .uponReceiving(description)
      .withRequest("GET", "/api/progression/ranking", (b) => b.query(query).headers(authHeaders()))
      .willRespondWith(200, (b) => b.headers(JSON_HEADERS).jsonBody(body));
  }

  it("GET ranking", async () => {
    await getRankingWith(playerState("is ranked"), "GET /api/progression/ranking", { page: "0" }, {
      gameDay: GAME_DAY,
      players: integer(2),
      page: integer(0),
      pageSize: integer(50),
      entries: eachLike(line(1, "99999999-8888-4777-8666-555555555555"), 1),
      me: line(2, PACT_PLAYER_ID)
    }).executeTest(async (server) => {
      useMockServer(server);
      const ranking = await getRanking(null, 0);
      expect(ranking.entries[0].displayName).toBe("Skyward");
      expect(ranking.me?.playerId).toBe(PACT_PLAYER_ID);
      expect(ranking.me?.position).toBe(2);
    });
  });

  it("GET ranking: me null", async () => {
    await getRankingWith(
      playerState("is not ranked"),
      "GET /api/progression/ranking?tier=REGIONAL: me null",
      { tier: "REGIONAL", page: "0" },
      {
        gameDay: GAME_DAY,
        players: integer(1),
        page: integer(0),
        pageSize: integer(50),
        entries: eachLike(line(1, "99999999-8888-4777-8666-555555555555"), 1),
        me: null
      }
    ).executeTest(async (server) => {
      useMockServer(server);
      const ranking = await getRanking("REGIONAL", 0);
      expect(ranking.me).toBeNull();
      expect(ranking.entries).toHaveLength(1);
    });
  });

  it("GET ranking: gameDay null", async () => {
    await getRankingWith(
      playerState("sees no ranking snapshot yet"),
      "GET /api/progression/ranking: gameDay null",
      { page: "0" },
      { gameDay: null, players: integer(0), page: integer(0), pageSize: integer(50), entries: [], me: null }
    ).executeTest(async (server) => {
      useMockServer(server);
      const ranking = await getRanking(null, 0);
      expect(ranking.gameDay).toBeNull();
      expect(ranking.entries).toEqual([]);
    });
  });

  function rankingError(description: string, query: Record<string, string>, code: string, call: () => Promise<unknown>) {
    return pact
      .addInteraction()
      .given(playerLoggedIn())
      .uponReceiving(description)
      .withRequest("GET", "/api/progression/ranking", (b) => b.query(query).headers(authHeaders()))
      .willRespondWith(400, (b) => b.headers(PROBLEM_HEADERS).jsonBody(problem(code)))
      .executeTest(async (server) => {
        useMockServer(server);
        await expect(call()).rejects.toMatchObject({ status: 400, code });
      });
  }

  it("GET ranking: progression.invalid_tier", async () => {
    await rankingError(
      "GET /api/progression/ranking: progression.invalid_tier",
      { tier: "UNKNOWN", page: "0" },
      PROGRESSION_ERRORS.invalidTier,
      () => getRanking("UNKNOWN" as Tier, 0)
    );
  });

  it("GET ranking: progression.invalid_page", async () => {
    await rankingError(
      "GET /api/progression/ranking: progression.invalid_page",
      { page: "-1" },
      PROGRESSION_ERRORS.invalidPage,
      () => getRanking(null, -1)
    );
  });

  it("GET characteristic points", async () => {
    await pact
      .addInteraction()
      .given(playerState("has characteristic points"))
      .uponReceiving("GET /api/progression/characteristic-points")
      .withRequest("GET", "/api/progression/characteristic-points", (b) => b.headers(authHeaders()))
      .willRespondWith(200, (b) => b.headers(JSON_HEADERS).jsonBody(points))
      .executeTest(async (server) => {
        useMockServer(server);
        const result = await getCharacteristicPoints();
        expect(result).toEqual({
          unallocated: 20,
          allocated: { VALUE_FOR_MONEY: 0, COMFORT: 30, RELIABILITY: 0, ONBOARD_EXPERIENCE: 0, EXTRAS: 0 },
          capPerCharacteristic: 300,
          step: 10
        });
      });
  });

  it("POST characteristic points", async () => {
    await pact
      .addInteraction()
      .given(playerState("has characteristic points"))
      .uponReceiving("POST /api/progression/characteristic-points")
      .withRequest("POST", "/api/progression/characteristic-points", (b) =>
        b.headers(authHeaders(true)).jsonBody({ characteristic: "COMFORT", points: 10 })
      )
      .willRespondWith(200, (b) => b.headers(JSON_HEADERS).jsonBody({ ...points, unallocated: integer(10) }))
      .executeTest(async (server) => {
        useMockServer(server);
        const result = await allocatePoints({ characteristic: "COMFORT", points: 10 });
        expect(result.unallocated).toBe(10);
      });
  });

  const allocationErrors: Array<{ code: string; status: number; characteristic: string; amount: number; state: string }> = [
    { code: PROGRESSION_ERRORS.pointsUnavailable, status: 409, characteristic: "COMFORT", amount: 500, state: "has too few unallocated points" },
    { code: PROGRESSION_ERRORS.characteristicCap, status: 409, characteristic: "COMFORT", amount: 300, state: "would pass the cap of COMFORT" },
    { code: PROGRESSION_ERRORS.invalidPoints, status: 400, characteristic: "COMFORT", amount: 7, state: "allocates points off the step" },
    { code: PROGRESSION_ERRORS.invalidCharacteristic, status: 400, characteristic: "SAFETY", amount: 10, state: "allocates to SAFETY" }
  ];

  for (const error of allocationErrors) {
    it(`POST characteristic points: ${error.code}`, async () => {
      await pact
        .addInteraction()
        .given(playerState(error.state))
        .uponReceiving(`POST /api/progression/characteristic-points: ${error.code}`)
        .withRequest("POST", "/api/progression/characteristic-points", (b) =>
          b.headers(authHeaders(true)).jsonBody({ characteristic: error.characteristic, points: error.amount })
        )
        .willRespondWith(error.status, (b) => b.headers(PROBLEM_HEADERS).jsonBody(problem(error.code)))
        .executeTest(async (server) => {
          useMockServer(server);
          const call = allocatePoints({ characteristic: error.characteristic as "COMFORT", points: error.amount });
          await expect(call).rejects.toBeInstanceOf(ApiError);
          await expect(call).rejects.toMatchObject({ status: error.status, code: error.code });
        });
    });
  }
});
