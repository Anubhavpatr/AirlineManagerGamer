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
import { getHomeDashboard, NOT_READY } from "./homeApi";
import { shouldShowCrisisCard } from "../model/crisis";

/**
 * Consumer pact `web` -> `home-view-service` (ADR 0034): the Home read model. The full dashboard,
 * then one interaction per nullable block the Home screen reads (`player`, `wallet`, `gameTime`,
 * `fleet`, `operations`, `standing`), `player.avatarUrl` null (the badge shows initials), the unpaid day (`operations.revenue` / `costs` null, older
 * days without `structuralProfit`), the unranked standing (`standing.position` null) and the 404
 * `home.not_ready` the screen waits on. `airline` is always null (no source yet) and `badges` zero.
 */
const { boolean, eachLike, equal, integer, number, regex, string } = MatchersV3;
const pact = webPact("home-view-service");

const DATE = regex("\\d{4}-\\d{2}-\\d{2}", "2066-09-12");
const INSTANT = regex("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}Z", "2066-09-12T05:26:00Z");
const UUID_EXAMPLE = "0193b2a4-7c1e-7d55-9f0e-2a0d6c3b9e11";

const AVATAR = "https://cdn.example.com/a/pilot1.png";
const player = { id: string(PACT_PLAYER_ID), displayName: string("Skyward"), avatarUrl: string(AVATAR), rank: integer(3) };
const wallet = { cash: integer(51003523), credits: integer(1), prestige: integer(2800), researchPoints: integer(26200000) };
const gameTime = { now: INSTANT, speed: integer(60) };
const route = {
  id: string(UUID_EXAMPLE),
  from: string("DXB"),
  to: string("LHR"),
  fromLat: number(25.2532),
  fromLon: number(55.3657),
  toLat: number(51.47),
  toLon: number(-0.4543)
};
const hub = { hubId: string(UUID_EXAMPLE), iata: string("DXB"), latitude: number(25.2528), longitude: number(55.3644) };
const badges = { tasks: integer(0), research: integer(0), lottery: integer(0), stock: integer(0) };
const fleet = { aircraft: integer(3), unassigned: integer(1), onOrder: integer(2) };
const operations = {
  gameDay: DATE,
  revenue: integer(120500),
  costs: integer(98250),
  profit: integer(22250),
  unpaid: boolean(false),
  lastSevenDays: eachLike({ gameDay: DATE, profit: integer(22250), structuralProfit: integer(20000) }, 1)
};
const standing = {
  stars: integer(2),
  tier: string("REGIONAL"),
  sevenDayAverage: integer(20000),
  gameDay: DATE,
  position: integer(3),
  players: integer(12),
  positions: eachLike({ gameDay: DATE, position: integer(3) }, 1)
};

const full = {
  player,
  airline: null,
  wallet,
  gameTime,
  routes: eachLike(route, 1),
  badges,
  fleet,
  hubs: eachLike(hub, 1),
  operations,
  standing
};

function home(state: string, description: string, body: unknown) {
  return pact
    .addInteraction()
    .given(playerState(state))
    .uponReceiving(description)
    .withRequest("GET", "/api/home/me", (b) => b.headers(authHeaders()))
    .willRespondWith(200, (b) => b.headers(JSON_HEADERS).jsonBody(body));
}

describe("web -> home-view-service", () => {
  it("GET home", async () => {
    await home("has a full dashboard", "GET /api/home/me", full).executeTest(async (server) => {
      useMockServer(server);
      const dashboard = await getHomeDashboard();
      expect(dashboard.player?.displayName).toBe("Skyward");
      expect(dashboard.player?.avatarUrl).toBe(AVATAR);
      expect(dashboard.wallet?.cash).toBe(51003523);
      expect(dashboard.gameTime).toEqual({ now: "2066-09-12T05:26:00Z", speed: 60 });
      expect(dashboard.routes[0].from).toBe("DXB");
      expect(dashboard.hubs?.[0].iata).toBe("DXB");
      expect(dashboard.fleet).toEqual({ aircraft: 3, unassigned: 1, onOrder: 2 });
      expect(dashboard.operations?.lastSevenDays?.[0].structuralProfit).toBe(20000);
      expect(dashboard.standing?.position).toBe(3);
    });
  });

  const nullBlocks: Array<{ field: keyof typeof full; state: string }> = [
    { field: "player", state: "has no player section yet" },
    { field: "wallet", state: "has no wallet section yet" },
    { field: "gameTime", state: "sees no game time yet" },
    { field: "fleet", state: "has no fleet section yet" },
    { field: "operations", state: "has no daily result yet" },
    { field: "standing", state: "has no standing yet" }
  ];
  for (const block of nullBlocks) {
    it(`GET home: ${block.field} null`, async () => {
      await home(block.state, `GET /api/home/me: ${block.field} null`, { ...full, [block.field]: null }).executeTest(
        async (server) => {
          useMockServer(server);
          const dashboard = await getHomeDashboard();
          expect(dashboard[block.field]).toBeNull();
        }
      );
    });
  }

  it("GET home: player.avatarUrl null", async () => {
    await home("has no avatar", "GET /api/home/me: player.avatarUrl null", { ...full, player: { ...player, avatarUrl: null } }).executeTest(
      async (server) => {
        useMockServer(server);
        expect((await getHomeDashboard()).player?.avatarUrl).toBeNull();
      }
    );
  });

  it("GET home: operations.revenue null (unpaid day)", async () => {
    await home("has an unpaid last day", "GET /api/home/me: operations.revenue null", {
      ...full,
      operations: {
        gameDay: DATE,
        revenue: null,
        costs: null,
        profit: integer(-4100),
        unpaid: equal(true),
        lastSevenDays: eachLike({ gameDay: DATE, profit: integer(-4100), structuralProfit: null }, 1)
      }
    }).executeTest(async (server) => {
      useMockServer(server);
      const { operations: result } = await getHomeDashboard();
      expect(result?.revenue).toBeNull();
      expect(result?.costs).toBeNull();
      expect(result?.unpaid).toBe(true);
      expect(result?.lastSevenDays?.[0].structuralProfit).toBeNull();
    });
  });

  it("GET home: standing.position null", async () => {
    await home("is not ranked yet", "GET /api/home/me: standing.position null", {
      ...full,
      standing: { ...standing, position: null, players: null, positions: [] }
    }).executeTest(async (server) => {
      useMockServer(server);
      const { standing: result } = await getHomeDashboard();
      expect(result?.position).toBeNull();
      expect(result?.players).toBeNull();
    });
  });

  // Round 11 (brief Part 3): the crisis card reads a negative `standing.sevenDayAverage`. home-view has no
  // state with a loss on average and no backend change this round, so the interaction uses the full
  // dashboard state and pins the field as a signed integer (decision 16 of agent-servicesui.md).
  it("GET home: standing.sevenDayAverage negative", async () => {
    await home("has a full dashboard", "GET /api/home/me: standing.sevenDayAverage negative", {
      ...full,
      standing: { ...standing, sevenDayAverage: integer(-4100) }
    }).executeTest(async (server) => {
      useMockServer(server);
      const dashboard = await getHomeDashboard();
      expect(dashboard.standing?.sevenDayAverage).toBe(-4100);
      expect(shouldShowCrisisCard(dashboard)).toBe(true);
    });
  });

  it("GET home: home.not_ready", async () => {
    await pact
      .addInteraction()
      .given(playerState("has no dashboard yet"))
      .uponReceiving("GET /api/home/me: home.not_ready")
      .withRequest("GET", "/api/home/me", (b) => b.headers(authHeaders()))
      .willRespondWith(404, (b) => b.headers(PROBLEM_HEADERS).jsonBody(problem(NOT_READY)))
      .executeTest(async (server) => {
        useMockServer(server);
        await expect(getHomeDashboard()).rejects.toMatchObject({ status: 404, code: NOT_READY });
      });
  });
});
