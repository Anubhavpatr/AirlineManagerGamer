// @vitest-environment node
import { MatchersV3 } from "@pact-foundation/pact";
import { describe, expect, it } from "vitest";
import {
  authHeaders,
  JSON_HEADERS,
  playerState,
  problem,
  PROBLEM_HEADERS,
  useMockServer,
  webPact
} from "../../../shared/testing/pact/webPact";
import {
  setFares,
  setSpending,
  getCharacteristics,
  getForecast,
  getRouteMarket,
  getStudy,
  listResults,
  listRouteMarkets,
  OPERATIONS_ERRORS,
  requestAudit,
  requestSimulation
} from "./operationsApi";

/**
 * Consumer pact `web` -> `operations-service` (ADR 0034): route markets and fares, simulations and
 * audits (both result shapes, `result` null while pending), daily results, characteristics and the
 * spending level. Nullable fields the screens read: `faresChangeableAt`, `spendingChangeableAt`,
 * `gameDay` of the characteristics, `result`/`gameDay`/`ageGameDays` of a pending study. Each error
 * code the operations messages map is one interaction. Round 11: the characteristics carry the
 * additive `services` block (READY-services-api.md: all six keys in every characteristics state).
 * Round 12 (brief T-f, M-c, T-h and M-e web rows): the additive `training` block on its own state, and
 * the structural forecast with yesterday ACTUAL, yesterday ESTIMATE and no game day yet.
 */
const { eachLike, equal, integer, number, regex, string } = MatchersV3;
const pact = webPact("operations-service");

const ROUTE_ID = "33333333-3333-4333-8333-333333333333";
const STUDY_ID = "0193b2a4-7c1e-7d55-9f0e-2a0d6c3b9eaa";
const AIRCRAFT_ID = "66666666-6666-4666-8666-666666666666";
const INSTANT = regex("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}(\\.\\d+)?Z", "2026-12-15T10:00:00Z");
const DATE = regex("\\d{4}-\\d{2}-\\d{2}", "2026-12-14");
const STUDY_STATUS = (s: string) => regex("PENDING_PAYMENT|COMPLETED|CANCELLED", s);

const perClass = (e: number, b: number, f: number) => ({ economy: integer(e), business: integer(b), first: integer(f) });
const fractions = { economy: number(0.45), business: number(0.3), first: number(0) };
const estimate = {
  fares: perClass(130, 338, 585),
  referenceFares: perClass(130, 338, 585),
  demandPerDay: perClass(120, 14, 2),
  offeredSeatsPerDay: perClass(60, 12, 0),
  loadFactor: fractions,
  estimatedDailyProfit: integer(4200)
};
const market = (faresChangeableAt: unknown) => ({
  routeId: string(ROUTE_ID),
  from: string("AAA"),
  to: string("BBB"),
  ...estimate,
  faresChangeableAt
});
const detail = {
  ...market(INSTANT),
  aircraft: eachLike({ aircraftId: string(AIRCRAFT_ID), departuresPerWeek: integer(2), estimatedDailyProfit: integer(4200) }, 1)
};
const auditFigures = { idealFare: integer(130), weeklyDemand: integer(840), demandPerDay: integer(120), weeklyTurnover: integer(218400) };
const characteristics = (gameDay: unknown, spendingChangeableAt: unknown) => ({
  gameDay,
  spendingLevel: integer(-100),
  spendingChangeableAt,
  values: {
    VALUE_FOR_MONEY: integer(500),
    COMFORT: integer(540),
    RELIABILITY: integer(500),
    ONBOARD_EXPERIENCE: integer(500),
    EXTRAS: integer(500),
    SAFETY: integer(500)
  },
  researchPoints: { VALUE_FOR_MONEY: integer(0), COMFORT: integer(40), RELIABILITY: integer(0), ONBOARD_EXPERIENCE: integer(0), EXTRAS: integer(0) },
  bonuses: {
    economyShortHaulPercent: number(1.5),
    premiumPercent: number(0),
    economyBusinessPercent: number(0),
    longHaulPercent: number(0),
    extrasPerPassenger: number(0),
    costPercent: number(-10)
  },
  // Round 11 (brief S-d): the points from services per characteristic, read by the characteristics panel.
  services: {
    VALUE_FOR_MONEY: integer(-7),
    COMFORT: integer(14),
    RELIABILITY: integer(0),
    ONBOARD_EXPERIENCE: integer(0),
    EXTRAS: integer(0),
    SAFETY: integer(0)
  }
});

type Options = { body?: unknown; query?: Record<string, string> };
function call(state: string, description: string, method: string, path: string, options: Options = {}) {
  return pact
    .addInteraction()
    .given(playerState(state))
    .uponReceiving(description)
    .withRequest(method, path, (b) => {
      if (options.query) b.query(options.query);
      b.headers(authHeaders(options.body !== undefined));
      if (options.body !== undefined) b.jsonBody(options.body);
    });
}
function ok(state: string, description: string, method: string, path: string, status: number, body: unknown, run: () => Promise<void>, options: Options = {}) {
  return call(state, description, method, path, options)
    .willRespondWith(status, (b) => b.headers(JSON_HEADERS).jsonBody(body))
    .executeTest(async (server) => {
      useMockServer(server);
      await run();
    });
}
function failure(state: string, description: string, method: string, path: string, status: number, code: string, run: () => Promise<unknown>, options: Options = {}) {
  return call(state, `${description}: ${code}`, method, path, options)
    .willRespondWith(status, (b) => b.headers(PROBLEM_HEADERS).jsonBody(problem(code)))
    .executeTest(async (server) => {
      useMockServer(server);
      await expect(run()).rejects.toMatchObject({ status, code });
    });
}

const MARKET = "has a route market AAA-BBB";
const routePath = `/api/operations/routes/${ROUTE_ID}`;

describe("web -> operations-service: markets", () => {
  it("GET routes", () =>
    ok(MARKET, "GET /api/operations/routes", "GET", "/api/operations/routes", 200, eachLike(market(INSTANT), 1), async () => {
      const [m] = await listRouteMarkets();
      expect(m).toMatchObject({ routeId: ROUTE_ID, fares: { economy: 130 }, faresChangeableAt: "2026-12-15T10:00:00Z" });
    }));

  it("GET routes: faresChangeableAt null", () =>
    ok("has a route market AAA-BBB whose fares may change now", "GET /api/operations/routes: faresChangeableAt null", "GET", "/api/operations/routes", 200,
      eachLike(market(null), 1),
      async () => {
        expect((await listRouteMarkets())[0].faresChangeableAt).toBeNull();
      }));

  it("GET route", () =>
    ok(MARKET, "GET /api/operations/routes/{routeId}", "GET", routePath, 200, detail, async () => {
      expect((await getRouteMarket(ROUTE_ID)).aircraft[0]).toEqual({ aircraftId: AIRCRAFT_ID, departuresPerWeek: 2, estimatedDailyProfit: 4200 });
    }));

  it("GET route: operations.route_market_not_found", () => {
    const missing = "0193b2a4-7c1e-7d55-9f0e-2a0d6c3b9e96";
    return failure(MARKET, "GET /api/operations/routes/{routeId}", "GET", `/api/operations/routes/${missing}`, 404, OPERATIONS_ERRORS.routeMarketNotFound, () => getRouteMarket(missing));
  });

  const fares = { economy: 130, business: 338, first: 585 };
  it("PUT fares", () =>
    ok(MARKET, "PUT /api/operations/routes/{routeId}/fares", "PUT", `${routePath}/fares`, 200, detail, async () => {
      expect((await setFares(ROUTE_ID, fares)).fares).toEqual(fares);
    }, { body: fares }));

  const fareErrors = [
    { code: OPERATIONS_ERRORS.fareOutOfRange, status: 400, body: { economy: 10, business: 338, first: 585 } },
    { code: OPERATIONS_ERRORS.fareChangeCooldown, status: 409, body: { economy: 140, business: 338, first: 585 } },
    { code: OPERATIONS_ERRORS.routeClosed, status: 409, body: { economy: 150, business: 338, first: 585 } }
  ];
  for (const e of fareErrors) {
    it(`PUT fares: ${e.code}`, () =>
      failure("cannot change some things", "PUT /api/operations/routes/{routeId}/fares", "PUT", `${routePath}/fares`, e.status, e.code, () => setFares(ROUTE_ID, e.body), { body: e.body }));
  }
});

describe("web -> operations-service: studies", () => {
  const accepted = { studyId: string(STUDY_ID), status: STUDY_STATUS("PENDING_PAYMENT"), cost: integer(5000), baseCost: integer(5000), discountPercent: integer(0) };
  const fares = { economy: 100, business: 300, first: 500 };
  it("POST simulations", () =>
    ok(MARKET, "POST /api/operations/routes/{routeId}/simulations", "POST", `${routePath}/simulations`, 202, accepted, async () => {
      expect(await requestSimulation(ROUTE_ID, fares)).toEqual({ studyId: STUDY_ID, status: "PENDING_PAYMENT", cost: 5000, baseCost: 5000, discountPercent: 0 });
    }, { body: fares }));

  it("POST audits", () =>
    ok(MARKET, "POST /api/operations/audits", "POST", "/api/operations/audits", 202, { ...accepted, cost: integer(10000), baseCost: integer(10000) }, async () => {
      expect((await requestAudit({ from: "DXB", to: "LHR" })).cost).toBe(10000);
    }, { body: { from: "DXB", to: "LHR" } }));

  const study = (kind: string, result: unknown) => ({
    studyId: string(STUDY_ID),
    kind: equal(kind),
    status: STUDY_STATUS("COMPLETED"),
    cost: integer(5000),
    gameDay: DATE,
    ageGameDays: integer(2),
    result,
    baseCost: integer(5000),
    discountPercent: integer(0)
  });

  it("GET study (simulation)", () =>
    ok("has a completed simulation", "GET /api/operations/studies/{studyId}: simulation", "GET", `/api/operations/studies/${STUDY_ID}`, 200, study("SIMULATION", estimate), async () => {
      const s = await getStudy(STUDY_ID);
      expect(s).toMatchObject({ kind: "SIMULATION", status: "COMPLETED", ageGameDays: 2 });
      expect(s.result?.economy.idealFare).toBe(130);
    }));

  it("GET study (audit)", () =>
    ok("has a completed audit", "GET /api/operations/studies/{studyId}: audit", "GET", `/api/operations/studies/${STUDY_ID}`, 200,
      study("AUDIT", { distanceKm: integer(5493), classes: { economy: auditFigures, business: auditFigures, first: auditFigures } }),
      async () => {
        const s = await getStudy(STUDY_ID);
        expect(s.result?.economy).toEqual({ idealFare: 130, demand: 120, turnover: 31200 });
      }));

  it("GET study: result null", () =>
    ok("has a simulation waiting for payment", "GET /api/operations/studies/{studyId}: result null", "GET", `/api/operations/studies/${STUDY_ID}`, 200,
      { ...study("SIMULATION", null), status: STUDY_STATUS("PENDING_PAYMENT"), gameDay: null, ageGameDays: null },
      async () => {
        expect(await getStudy(STUDY_ID)).toMatchObject({ status: "PENDING_PAYMENT", gameDay: null, ageGameDays: null, result: null });
      }));

  it("GET study: operations.study_not_found", () => {
    const missing = "0193b2a4-7c1e-7d55-9f0e-2a0d6c3b9e95";
    return failure(MARKET, "GET /api/operations/studies/{studyId}", "GET", `/api/operations/studies/${missing}`, 404, OPERATIONS_ERRORS.studyNotFound, () => getStudy(missing));
  });
});

describe("web -> operations-service: results and characteristics", () => {
  it("GET results", () =>
    ok("has a settled day", "GET /api/operations/results", "GET", "/api/operations/results", 200,
      eachLike({
        gameDay: DATE,
        revenue: integer(26000),
        costs: integer(9200),
        profit: integer(16800),
        status: regex("SETTLED|UNPAID|PENDING|PENDING_PAYMENT", "SETTLED"),
        lines: eachLike({ routeId: string(ROUTE_ID), passengers: integer(200), revenue: integer(26000), costs: integer(9200) }, 1),
        loanCharges: integer(1815),
        // Round 10 (B1): the results table shows the day's payroll; structuralProfit = 26000 − 9200 − 1815 − 1200.
        payroll: integer(1200),
        structuralProfit: integer(13785)
      }, 1),
      async () => {
        const [day] = await listResults(7);
        expect(day).toMatchObject({ gameDay: "2026-12-14", status: "SETTLED", loanCharges: 1815, payroll: 1200, structuralProfit: 13785 });
      },
      { query: { days: "7" } }));

  it("GET characteristics", () =>
    ok("has characteristics", "GET /api/operations/characteristics", "GET", "/api/operations/characteristics", 200, characteristics(DATE, INSTANT), async () => {
      const c = await getCharacteristics();
      expect(c).toMatchObject({ gameDay: "2026-12-14", spendingLevel: -100, spendingChangeableAt: "2026-12-15T10:00:00Z" });
      expect(c.values.COMFORT).toBe(540);
      expect(c.researchPoints.COMFORT).toBe(40);
      expect(c.services).toEqual({ VALUE_FOR_MONEY: -7, COMFORT: 14, RELIABILITY: 0, ONBOARD_EXPERIENCE: 0, EXTRAS: 0, SAFETY: 0 });
    }));

  it("GET characteristics: spendingChangeableAt null", () =>
    ok("may change its spending now", "GET /api/operations/characteristics: spendingChangeableAt null", "GET", "/api/operations/characteristics", 200, characteristics(DATE, null), async () => {
      expect((await getCharacteristics()).spendingChangeableAt).toBeNull();
    }));

  it("GET characteristics: gameDay null", () =>
    ok("has no game day yet", "GET /api/operations/characteristics: gameDay null", "GET", "/api/operations/characteristics", 200, characteristics(null, null), async () => {
      expect((await getCharacteristics()).gameDay).toBeNull();
    }));

  it("PUT spending", () =>
    ok("has characteristics", "PUT /api/operations/spending", "PUT", "/api/operations/spending", 200, characteristics(DATE, INSTANT), async () => {
      expect((await setSpending(-100)).spendingLevel).toBe(-100);
    }, { body: { level: -100 } }));

  const spendingErrors = [
    { code: OPERATIONS_ERRORS.spendingOutOfRange, status: 400, level: 501 },
    { code: OPERATIONS_ERRORS.spendingChangeCooldown, status: 409, level: 10 }
  ];
  for (const e of spendingErrors) {
    it(`PUT spending: ${e.code}`, () =>
      failure("cannot change some things", "PUT /api/operations/spending", "PUT", "/api/operations/spending", e.status, e.code, () => setSpending(e.level), { body: { level: e.level } }));
  }
});

describe("web -> operations-service: training points and the structural forecast (round 12)", () => {
  it("GET characteristics: training", () =>
    ok("has training points", "GET /api/operations/characteristics: training", "GET", "/api/operations/characteristics", 200,
      {
        ...characteristics(DATE, INSTANT),
        training: {
          VALUE_FOR_MONEY: integer(0),
          COMFORT: integer(0),
          RELIABILITY: integer(20),
          ONBOARD_EXPERIENCE: integer(0),
          EXTRAS: integer(0),
          SAFETY: integer(10)
        }
      },
      async () => {
        expect((await getCharacteristics()).training).toEqual({ VALUE_FOR_MONEY: 0, COMFORT: 0, RELIABILITY: 20, ONBOARD_EXPERIENCE: 0, EXTRAS: 0, SAFETY: 10 });
      }));

  const day = (gameDay: string, kind: string, turnover: number, flightCosts: number) => ({
    gameDay: regex("\\d{4}-\\d{2}-\\d{2}", gameDay),
    kind,
    turnover: integer(turnover),
    flightCosts: integer(flightCosts),
    loanCharges: integer(1815),
    payroll: integer(1200),
    structuralProfit: integer(turnover - flightCosts - 1815 - 1200)
  });
  /** Yesterday, today, tomorrow and today + 8 (M-c), in that order. */
  const days = (yesterday: string) => [
    day("2026-12-14", yesterday, 26000, 9200),
    day("2026-12-15", "ESTIMATE", 25000, 9000),
    day("2026-12-16", "ESTIMATE", 24000, 9000),
    day("2026-12-23", "ESTIMATE", 27000, 9500)
  ];

  for (const [state, yesterday] of [
    ["has a forecast", "ACTUAL"],
    ["has a forecast without yesterday's result", "ESTIMATE"]
  ] as const) {
    it(`GET forecast: yesterday ${yesterday}`, () =>
      ok(state, `GET /api/operations/forecast: yesterday ${yesterday}`, "GET", "/api/operations/forecast", 200, { gameDay: regex("\\d{4}-\\d{2}-\\d{2}", "2026-12-15"), days: days(yesterday) }, async () => {
        const f = await getForecast();
        expect(f.gameDay).toBe("2026-12-15");
        expect(f.days.map((d) => d.kind)).toEqual([yesterday, "ESTIMATE", "ESTIMATE", "ESTIMATE"]);
        expect(f.days[0]).toEqual({ gameDay: "2026-12-14", kind: yesterday, turnover: 26000, flightCosts: 9200, loanCharges: 1815, payroll: 1200, structuralProfit: 13785 });
        expect(f.days[3]?.structuralProfit).toBe(14485);
      }));
  }

  it("GET forecast: gameDay null", () =>
    ok("has no game day yet", "GET /api/operations/forecast: gameDay null", "GET", "/api/operations/forecast", 200, { gameDay: null, days: [] }, async () => {
      expect(await getForecast()).toEqual({ gameDay: null, days: [] });
    }));
});
